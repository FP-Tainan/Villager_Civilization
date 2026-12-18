package net.villagercivilization.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.citizen.Gender;
import net.villagercivilization.citizen.IdentityGenerator;
import net.villagercivilization.client.CitizenSheetScreen;
import net.villagercivilization.client.HouseSheetScreen;
import net.villagercivilization.client.RequestBoardScreen;
import net.villagercivilization.client.VillageSheetScreen;
import net.villagercivilization.family.Families;
import net.villagercivilization.housing.Beds;
import net.villagercivilization.housing.HouseData;
import net.villagercivilization.housing.Housing;
import net.villagercivilization.network.CitizenSheetPayload;
import net.villagercivilization.network.HouseSheetPayload;
import net.villagercivilization.network.RequestBoardPayload;
import net.villagercivilization.network.VillageSheetPayload;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.reputation.ReputationAction;
import net.villagercivilization.reputation.ReputationService;
import net.villagercivilization.request.RequestData;
import net.villagercivilization.request.Requests;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;
import net.villagercivilization.village.VillageContent;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Tira os prints das telas do mod ({@code ./gradlew runClientGameTest}). Abre o jogo de verdade,
 * monta uma cena pequena (uma casa registrada, um casal, um guarda e uma vila fundada) e
 * fotografa o mundo e as três telas. Os dados das telas saem do registro de verdade; só o
 * envio pela rede é pulado. As imagens ficam em {@code build/run/clientGameTest/screenshots}.
 */
public class ScreenshotClientTest implements FabricClientGameTest {

    private record Scene(BlockPos origin, BlockPos register, BlockPos marker, int first, int second) {
    }

    private record Sheets(CitizenSheetPayload citizen, HouseSheetPayload house, VillageSheetPayload village) {
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        // O jogo em português, que é a língua em que o mod foi escrito.
        CompletableFuture<Void> reload = context.computeOnClient(client -> {
            client.options.languageCode = "pt_br";
            client.getLanguageManager().setSelected("pt_br");
            return client.reloadResourcePacks();
        });
        context.waitFor(client -> reload.isDone(), 2400);

        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            TestServerContext server = world.getServer();
            server.runCommand("time set noon");
            server.runCommand("weather clear");
            server.runCommand("gamerule spawn_mobs false");
            Scene scene = server.computeOnServer(ScreenshotClientTest::build);
            BlockPos o = scene.origin();
            server.runCommand(String.format(Locale.ROOT, "tp @p %d.5 %d %d.5 0 5", o.getX(), o.getY(), o.getZ()));
            // A luz da tocha precisa de alguns ticks para a casa ser medida como iluminada.
            context.waitTicks(40);
            Sheets sheets = server.computeOnServer(minecraft -> populate(minecraft, scene));
            context.waitTicks(20);
            world.getConnection().waitForChunksRender();
            context.takeScreenshot("1_mundo");

            context.setScreen(() -> new CitizenSheetScreen(sheets.citizen()));
            context.waitTicks(5);
            context.takeScreenshot("2_ficha_do_cidadao");

            // A conversa: o botão da ficha abre o primeiro encontro, e cada resposta leva à fala seguinte.
            context.clickScreenButton("villagercivilization.talk.button.talk");
            context.waitForScreen(net.villagercivilization.client.TalkScreen.class);
            context.waitTicks(5);
            context.takeScreenshot("11_conversa");
            // O hostil abre de mais de um jeito: com a saudação seca ou cobrando o que lembra. Os dois aceitam desculpas.
            try {
                context.clickScreenButton("villagercivilization.dialogue.hostile_greeting.apologize");
            } catch (AssertionError other) {
                context.clickScreenButton("villagercivilization.dialogue.infraction.apologize");
            }
            context.waitTicks(20);
            context.takeScreenshot("12_desculpas");

            context.setScreen(() -> new VillageSheetScreen(sheets.village()));
            context.waitTicks(5);
            context.takeScreenshot("3_painel_da_vila");

            // Dentro da casa, olhando para o Registro de Residência.
            context.runOnClient(client -> client.setScreenAndShow(null));
            BlockPos r = scene.register();
            server.runCommand(String.format(Locale.ROOT, "tp @p %d.5 %d %d.5 -45 25", r.getX() - 3, r.getY(), r.getZ() - 3));
            context.waitTicks(20);
            world.getConnection().waitForChunksRender();
            context.takeScreenshot("4_casa_por_dentro");

            context.setScreen(() -> new HouseSheetScreen(sheets.house()));
            context.waitTicks(5);
            context.takeScreenshot("5_registro_de_casa");
            context.runOnClient(client -> client.setScreenAndShow(null));

            // O quadro de pedidos chega pela rede, como no jogo, e o botão é clicado de verdade.
            server.runCommand(String.format(Locale.ROOT, "tp @p %d.5 %d %d.5 0 5", o.getX(), o.getY(), o.getZ()));
            server.runOnServer(ScreenshotClientTest::openBoard);
            context.waitForScreen(RequestBoardScreen.class);
            context.waitTicks(5);
            context.takeScreenshot("6_quadro_de_pedidos");
            context.clickScreenButton("villagercivilization.request.button.accept");
            context.waitTicks(20);
            context.takeScreenshot("7_pedido_aceito");
            context.clickScreenButton("villagercivilization.request.button.deliver");
            context.waitTicks(20);
            context.takeScreenshot("8_pedido_entregue");

            // O mapa territorial: o botão do painel da vila pede o mapa ao servidor, como no jogo.
            context.setScreen(() -> new VillageSheetScreen(sheets.village()));
            context.waitTicks(5);
            context.clickScreenButton("villagercivilization.map.button");
            context.waitForScreen(net.villagercivilization.client.TerritoryMapScreen.class);
            // O aviso de receitas novas (da entrega) cobre o canto da tela por uns segundos.
            context.waitTicks(140);
            context.takeScreenshot("10_mapa_territorial");

            // O mesmo mapa para uma vila que não conhece nenhuma outra: de perto, com o chão e as casas.
            net.villagercivilization.network.TerritoryMapPayload alone = server.computeOnServer(minecraft -> {
                net.minecraft.server.level.ServerLevel level = minecraft.overworld();
                net.minecraft.server.level.ServerPlayer player = minecraft.getPlayerList().getPlayers().getFirst();
                net.villagercivilization.network.TerritoryMapPayload full = net.villagercivilization.network.TerritoryMapPayload.of(
                        Villages.villageAt(level, player.blockPosition()).orElseThrow(), CitizenRegistry.get(minecraft), player);
                var one = List.of(full.places().getFirst());
                return new net.villagercivilization.network.TerritoryMapPayload(full.village(), one, List.of(), full.playerX(), full.playerZ(),
                        net.villagercivilization.network.TerritoryMapPayload.Terrain.survey(level, one));
            });
            context.setScreen(() -> new net.villagercivilization.client.TerritoryMapScreen(alone));
            context.waitTicks(5);
            context.takeScreenshot("13_mapa_de_uma_vila");
            context.runOnClient(client -> client.setScreenAndShow(null));

            // Com a interface na escala 1, a ficha tem altura para a família ficar embaixo do perfil.
            context.runOnClient(client -> {
                client.options.guiScale().set(1);
                client.resizeGui();
            });
            context.waitTicks(10);
            context.setScreen(() -> new CitizenSheetScreen(sheets.citizen()));
            context.waitTicks(5);
            context.takeScreenshot("9_ficha_em_tela_alta");
            context.runOnClient(client -> client.setScreenAndShow(null));
        }
    }

    /** Monta o chão, a casa, o marco e os moradores em volta do jogador. */
    private static Scene build(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        BlockPos o = player.blockPosition().above(2);

        for (int x = -14; x <= 14; x++) {
            for (int z = -4; z <= 24; z++) {
                level.setBlockAndUpdate(o.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState());
                level.setBlockAndUpdate(o.offset(x, -2, z), Blocks.DIRT.defaultBlockState());
                for (int y = 0; y <= 8; y++) {
                    level.setBlockAndUpdate(o.offset(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
        }

        // A casa: 8x4x8 de tábuas, a porta virada para o jogador.
        BlockPos h = o.offset(-4, -1, 10);
        for (int x = 0; x < 8; x++) {
            for (int y = 0; y < 4; y++) {
                for (int z = 0; z < 8; z++) {
                    boolean shell = x == 0 || x == 7 || y == 0 || y == 3 || z == 0 || z == 7;
                    level.setBlockAndUpdate(h.offset(x, y, z), (shell ? Blocks.OAK_PLANKS : Blocks.AIR).defaultBlockState());
                }
            }
        }
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
        level.setBlockAndUpdate(h.offset(3, 1, 0), door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        level.setBlockAndUpdate(h.offset(3, 2, 0), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        level.setBlockAndUpdate(h.offset(1, 1, 6), Blocks.TORCH.defaultBlockState());
        level.setBlockAndUpdate(h.offset(6, 1, 1), Blocks.TORCH.defaultBlockState());
        level.setBlockAndUpdate(h.offset(6, 1, 3), Blocks.CHEST.defaultBlockState());
        BlockState bed = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("red_bed")).defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        for (int n = 0; n < 3; n++) {
            level.setBlockAndUpdate(h.offset(1, 1, 1 + n), bed.setValue(BlockStateProperties.BED_PART, BedPart.FOOT));
            level.setBlockAndUpdate(h.offset(2, 1, 1 + n), bed.setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
        }
        BlockPos register = h.offset(6, 1, 6);
        level.setBlockAndUpdate(register, VillageContent.HOUSE_REGISTER.defaultBlockState());

        level.setBlockAndUpdate(o.offset(2, 0, 7), VillageContent.REQUEST_BOARD.defaultBlockState());
        BlockPos marker = o.offset(4, 0, 6);
        level.setBlockAndUpdate(marker, VillageContent.VILLAGE_MARKER.defaultBlockState());

        int first = spawn(level, EntityTypes.VILLAGER, o.offset(-1, 0, 5), Gender.MALE);
        int second = spawn(level, EntityTypes.VILLAGER, o.offset(1, 0, 5), Gender.FEMALE);
        spawn(level, VillageContent.VILLAGE_GUARD, o.offset(-4, 0, 6), null);
        return new Scene(o, register, marker, first, second);
    }

    /** Gera os pedidos da vila, dá ao jogador o que um deles pede e manda o quadro a ele pela rede. */
    private static void openBoard(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        CitizenRegistry registry = CitizenRegistry.get(server);
        VillageData village = Villages.villageAt(level, player.blockPosition()).orElseThrow();
        for (var entity : level.getAllEntities()) {
            if (entity instanceof Mob mob && Citizens.isCitizen(mob)) {
                Citizens.resolve(level, mob);
            }
        }
        // O primeiro pedido do quadro é de itens, e o jogador já os tem: dá para aceitar e entregar.
        RequestData first = Requests.generate(registry, village, level.getRandom(), level.getGameTime()).orElseThrow();
        for (int tries = 0; tries < 30 && first.kind() != RequestData.Kind.DELIVER; tries++) {
            first.setState(RequestData.State.CANCELLED);
            first = Requests.generate(registry, village, level.getRandom(), level.getGameTime()).orElseThrow();
        }
        player.getInventory().add(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(first.target())), first.amount()));
        // Uma vila conhecida e sem ligação, longe dali: o quadro passa a pedir a estrada até ela.
        VillageData distant = Villages.found(level, player.blockPosition().offset(600, 0, 0), null, "Porto Azul").village();
        if (distant != null) {
            village.learn(distant.id());
        }
        for (int n = 0; n < 5; n++) {
            Requests.generate(registry, village, level.getRandom(), level.getGameTime());
        }
        ServerPlayNetworking.send(player, RequestBoardPayload.of(village, registry, player, level.getGameTime()));
    }

    /** Põe o morador parado, de frente para o jogador. */
    private static int spawn(ServerLevel level, EntityType<? extends Mob> type, BlockPos pos, @Nullable Gender gender) {
        Mob mob = type.create(level, EntitySpawnReason.MOB_SUMMONED);
        // O gênero sai do UUID da entidade: troca-se o UUID até sair o pedido.
        while (gender != null && IdentityGenerator.generate(mob.getUUID(), false, "", 0).gender() != gender) {
            mob.setUUID(UUID.randomUUID());
        }
        mob.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 180.0f, 0.0f);
        mob.setYHeadRot(180.0f);
        mob.setYBodyRot(180.0f);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        level.addFreshEntity(mob);
        return mob.getId();
    }

    /** Registra a casa, funda a vila, casa os dois aldeões e junta o que as telas mostram. */
    private static Sheets populate(MinecraftServer server, Scene scene) {
        ServerLevel level = server.overworld();
        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        CitizenRegistry registry = CitizenRegistry.get(server);

        HouseData house = Housing.register(level, scene.register(), player);
        VillageData village = Villages.found(level, scene.marker(), player, "Vale Verde").village();

        Villager first = (Villager) level.getEntity(scene.first());
        Villager second = (Villager) level.getEntity(scene.second());
        CitizenProfile a = Citizens.resolve(level, first);
        CitizenProfile b = Citizens.resolve(level, second);
        Housing.moveIn(registry, a, house);
        a.social().addRelation(b.id(), Families.MARRIAGE_RELATION);
        b.social().addRelation(a.id(), Families.MARRIAGE_RELATION);
        Families.tryMarry(level, a, b);
        Beds.assign(level, first, house);
        Beds.assign(level, second, house);
        // O casal tem um filho, e o jogador dá um empurrão num deles na frente do outro.
        Villager child = first.getBreedOffspring(level, second);
        if (child != null) {
            child.setAge(-24000);
            child.snapTo(first.getX() + 1.0, first.getY(), first.getZ() + 1.0, 180.0f, 0.0f);
            child.setNoAi(true);
            child.setPersistenceRequired();
            level.addFreshEntity(child);
        }
        // Vários feitos, bons e maus, para a lista de lembranças ter o que rolar.
        for (ReputationAction action : List.of(ReputationAction.GIVE_FOOD, ReputationAction.STEAL_CROP,
                ReputationAction.DEFEND_VILLAGE, ReputationAction.KILL_GOLEM, ReputationAction.ATTACK_VILLAGER)) {
            ReputationService.apply(player, action, second, second);
        }
        // Um ofício para o marido, para o quadro ter o que pedir.
        first.setVillagerData(first.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.LIBRARIAN));

        for (var entity : level.getAllEntities()) {
            if (entity instanceof Mob mob && Citizens.isCitizen(mob)) {
                Villages.assign(level, mob, false);
            }
        }
        // A vila da cena é a capital de um reino, para o painel mostrar reino e governante.
        var eldoria = net.villagercivilization.kingdom.Kingdoms.found(registry, village, "Eldoria", level.getGameTime());
        // Duas vizinhas que a vila conhece: uma do mesmo reino, com estrada; outra de outro reino, por mar.
        VillageData lake = Villages.found(level, scene.marker().offset(420, 0, -160), null, "Vila do Lago").village();
        VillageData stone = Villages.found(level, scene.marker().offset(-380, 0, 300), null, "Pedra Alta").village();
        if (lake != null && stone != null) {
            village.learn(lake.id());
            village.learn(stone.id());
            net.villagercivilization.kingdom.Kingdoms.join(registry, lake, eldoria);
            net.villagercivilization.kingdom.Kingdoms.found(registry, stone, "Valoria", level.getGameTime());
            net.villagercivilization.road.Roads.link(registry, village, lake, false, 460, List.of());
            net.villagercivilization.road.Roads.link(registry, village, stone, true, 480, List.of());
        }
        return new Sheets(CitizenSheetPayload.of(a, first.getId(), player.getUUID(), level.getGameTime(), registry),
                HouseSheetPayload.of(house, registry),
                VillageSheetPayload.of(village, registry, player, server));
    }
}
