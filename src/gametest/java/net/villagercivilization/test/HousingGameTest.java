package net.villagercivilization.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.citizen.Gender;
import net.villagercivilization.citizen.IdentityGenerator;
import net.villagercivilization.family.Families;
import net.villagercivilization.housing.Beds;
import net.villagercivilization.housing.HouseData;
import net.villagercivilization.housing.Housing;
import net.villagercivilization.housing.Invitations;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.village.VillageContent;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/** Residências, famílias e crescimento (0.3), numa casa de verdade montada bloco a bloco. */
public class HousingGameTest {

    /** Onde fica o Registro de Residência dentro da casa de teste. */
    private static final BlockPos REGISTER = new BlockPos(6, 1, 6);

    /**
     * Uma casa de tábuas de 8x4x8, com 6x6 de chão por dentro: uma porta, uma tocha, um baú e
     * {@code beds} camas (até 3). O Registro de Residência é posto, mas a casa ainda não é registrada.
     */
    static void buildHouse(GameTestHelper helper, int beds) {
        for (int x = 0; x < 8; x++) {
            for (int y = 0; y < 4; y++) {
                for (int z = 0; z < 8; z++) {
                    boolean shell = x == 0 || x == 7 || y == 0 || y == 3 || z == 0 || z == 7;
                    helper.setBlock(x, y, z, shell ? Blocks.OAK_PLANKS : Blocks.AIR);
                }
            }
        }
        BlockState door = Blocks.OAK_DOOR.defaultBlockState();
        helper.setBlock(new BlockPos(0, 1, 3), door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        helper.setBlock(new BlockPos(0, 2, 3), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        helper.setBlock(1, 1, 6, Blocks.TORCH);
        helper.setBlock(6, 1, 1, Blocks.CHEST);
        BlockState bed = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("red_bed")).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        for (int n = 0; n < beds; n++) {
            helper.setBlock(new BlockPos(1, 1, 1 + n), bed.setValue(BlockStateProperties.BED_PART, BedPart.FOOT));
            helper.setBlock(new BlockPos(2, 1, 1 + n), bed.setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
        }
        helper.setBlock(REGISTER, VillageContent.HOUSE_REGISTER);
    }

    /**
     * Roda {@code action} quando a luz da tocha da casa de {@link #buildHouse} acabou de se espalhar: o
     * canto mais longe dela já está claro. A luz leva alguns ticks, e quantos depende da carga do
     * servidor; esperar um número fixo falhava de vez em quando.
     */
    static void afterLight(GameTestHelper helper, Runnable action) {
        afterLight(helper, action, 40);
    }

    private static void afterLight(GameTestHelper helper, Runnable action, int tries) {
        helper.runAfterDelay(2, () -> {
            boolean lit = helper.getLevel().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, helper.absolutePos(new BlockPos(6, 2, 1))) > 0;
            if (lit || tries <= 0) {
                action.run();
            } else {
                afterLight(helper, action, tries - 1);
            }
        });
    }

    private static Villager villager(GameTestHelper helper, double x, double z) {
        return villager(helper, x, z, null);
    }

    /** Um aldeão do gênero pedido. O gênero sai do UUID da entidade, então troca-se o UUID até servir. */
    static Villager villager(GameTestHelper helper, double x, double z, @Nullable Gender gender) {
        Villager villager = EntityTypes.VILLAGER.create(helper.getLevel(), EntitySpawnReason.MOB_SUMMONED);
        helper.assertTrue(villager != null, "deveria criar o aldeão");
        while (gender != null && IdentityGenerator.generate(villager.getUUID(), false, "", 0).gender() != gender) {
            villager.setUUID(UUID.randomUUID());
        }
        villager.setPos(helper.absoluteVec(new Vec3(x, 1, z)));
        villager.setNoAi(true);
        helper.getLevel().addFreshEntity(villager);
        return villager;
    }

    /**
     * A varredura conta o que a casa tem, e a casa que perde as camas deixa de valer.
     * (Um buraco no teto não dá para provar aqui: a área de teste é fechada por barreiras, então o
     * interior continua fechado.)
     */
    @GameTest(maxTicks = 120)
    public void houseIsMeasured(GameTestHelper helper) {
        buildHouse(helper, 2);
        ServerLevel level = helper.getLevel();
        // a luz da tocha leva alguns ticks para se espalhar
        HousingGameTest.afterLight(helper, () -> {
            HouseData house = Housing.register(level, helper.absolutePos(REGISTER), null);
            helper.assertValueEqual(house.scan().problems(true), List.of(), "problemas da casa");
            helper.assertTrue(house.valid(), "a casa deveria valer");
            helper.assertValueEqual(house.capacity(), 2, "camas");
            helper.assertValueEqual(house.scan().doors(), 1, "portas");
            helper.assertValueEqual(house.scan().storage(), 1, "despensa");
            helper.assertValueEqual(house.scan().area(), 30, "chão livre");
            helper.assertValueEqual(house.scan().quality(), 100, "qualidade");

            Villager villager = villager(helper, 4.5, 4.5);
            helper.assertTrue(!Housing.settle(level, villager), "ninguém entra sozinho numa casa com escritura");
            CitizenProfile resident = Citizens.resolve(level, villager);
            helper.assertTrue(Housing.moveIn(CitizenRegistry.get(level.getServer()), resident, house), "com a escritura, ele se muda");
            helper.assertValueEqual(house.residents(), List.of(resident.id()), "moradores");

            // Tira as camas: a casa continua registrada, mas não abriga mais ninguém.
            for (int z = 1; z <= 2; z++) {
                helper.setBlock(2, 1, z, Blocks.AIR);
                helper.setBlock(1, 1, z, Blocks.AIR);
            }
            Housing.rescan(level, house);
            helper.assertTrue(!house.valid(), "casa sem cama não vale");
            helper.assertValueEqual(house.scan().problems(true), List.of("no_bed"), "o problema é não ter cama");
            helper.assertTrue(house.residents().isEmpty(), "ninguém mora numa casa que não vale");
            helper.assertTrue(resident.home().house().isEmpty(), "o morador ficou desabrigado");
            helper.assertTrue(Housing.houseAt(level, helper.absolutePos(REGISTER)).isPresent(), "o registro continua");

            // Quebrar o bloco de registro tira a casa do registro.
            helper.setBlock(REGISTER, Blocks.AIR);
            helper.assertTrue(Housing.houseAt(level, helper.absolutePos(REGISTER)).isEmpty(), "a casa saiu do registro");
            villager.discard();
            helper.succeed();
        });
    }

    /**
     * A escritura: usada numa cama, registra a casa em nome do jogador; ninguém entra nela sozinho,
     * nem toma uma cama dela; quem recebe a escritura se muda; e a casa não é contada duas vezes.
     */
    @GameTest(maxTicks = 120)
    public void theDeedMakesTheHouse(GameTestHelper helper) {
        buildHouse(helper, 2);
        helper.setBlock(REGISTER, Blocks.AIR);
        ServerLevel level = helper.getLevel();
        HousingGameTest.afterLight(helper, () -> {
            CitizenRegistry registry = CitizenRegistry.get(level.getServer());
            ServerPlayer player = helper.makeMockServerPlayerInLevel();
            Villager villager = villager(helper, 4.5, 4.5);
            BlockPos foot = helper.absolutePos(new BlockPos(1, 1, 1));
            BlockPos head = helper.absolutePos(new BlockPos(2, 1, 1));
            HouseData house = null;
            try {
                ItemStack deed = new ItemStack(VillageContent.HOUSE_INVITATION);
                helper.assertTrue(Invitations.boundHouse(deed).isEmpty(), "a escritura nasce em branco");
                Invitations.useOnBed(player, level, foot, level.getBlockState(foot), deed);
                house = Invitations.boundHouse(deed).flatMap(registry::findHouse).orElse(null);
                helper.assertTrue(house != null, "usada na cama, a escritura passa a ser da casa");
                helper.assertTrue(house.registered() && house.valid(), "a casa fica registrada e vale");
                helper.assertValueEqual(house.anchor(), head.asLong(), "a âncora é a cabeceira da cama");
                helper.assertTrue(house.owner().filter(player.getUUID()::equals).isPresent(), "em nome de quem lavrou");
                helper.assertValueEqual(house.capacity(), 2, "camas");

                // Sem a escritura ninguém mora ali, nem fica com uma cama de lá.
                helper.assertTrue(!Housing.settle(level, villager), "ninguém entra sozinho");
                villager.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), head));
                helper.assertTrue(!Housing.settle(level, villager), "nem por ter tomado a cama");
                helper.assertTrue(Beds.homeOf(level, villager).isEmpty(), "e a cama ele larga");
                Beds.reserve(level, house);
                helper.assertTrue(level.getPoiManager().take(type -> type.is(net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME),
                        (type, pos) -> pos.equals(head), head, 1).isEmpty(), "as camas ficam guardadas");

                // Entregue a escritura a quem confia no jogador, ele se muda e fica com a cama.
                CitizenProfile profile = Citizens.resolve(level, villager);
                helper.assertValueEqual(Invitations.use(player, level, villager, deed), Invitations.Answer.NOT_FRIENDLY, "o desconhecido recusa");
                profile.addReputation(player.getUUID(), 30);
                helper.assertValueEqual(Invitations.use(player, level, villager, deed), Invitations.Answer.ACCEPTED, "o conhecido aceita");
                helper.assertValueEqual(house.residents(), List.of(profile.id()), "morador");
                helper.assertTrue(Beds.sleepsIn(level, villager, house), "com cama na casa");

                // A mesma casa registrada de novo, pelo bloco antigo, continua sendo uma casa só.
                helper.setBlock(REGISTER, VillageContent.HOUSE_REGISTER);
                HouseData again = Housing.register(level, helper.absolutePos(REGISTER), null);
                helper.assertTrue(again == house, "é a mesma casa");
                helper.assertValueEqual(registry.houses().stream().filter(other -> other.scan().beds().contains(head.asLong())).count(), 1L,
                        "uma cama, uma casa");
                helper.assertValueEqual(house.residents(), List.of(profile.id()), "e o morador continua nela");
            } finally {
                helper.setBlock(REGISTER, Blocks.AIR);
                for (int z = 1; z <= 2; z++) {
                    helper.setBlock(2, 1, z, Blocks.AIR);
                    helper.setBlock(1, 1, z, Blocks.AIR);
                }
                if (house != null) {
                    Housing.rescan(level, house);
                    helper.assertTrue(registry.findHouse(house.id()).isEmpty(), "sem cama nenhuma, a casa da escritura some");
                }
                villager.discard();
                player.discard();
            }
            helper.succeed();
        });
    }

    /** A vila com gente sem casa pede uma casa nova: construída e com escritura, quem pediu se muda para ela. */
    @GameTest(maxTicks = 120)
    public void aHouseIsBuiltOnRequest(GameTestHelper helper) {
        buildHouse(helper, 2);
        helper.setBlock(REGISTER, Blocks.AIR);
        ServerLevel level = helper.getLevel();
        HousingGameTest.afterLight(helper, () -> {
            CitizenRegistry registry = CitizenRegistry.get(level.getServer());
            ServerPlayer player = helper.makeMockServerPlayerInLevel();
            BlockPos marker = helper.absolutePos(new BlockPos(4, 1, 4));
            player.setPos(marker.getX() + 0.5, marker.getY(), marker.getZ() + 0.5);
            long now = level.getGameTime();
            net.villagercivilization.settlement.VillageData village = net.villagercivilization.settlement.Villages.found(level, marker, player, "").village();
            helper.assertTrue(village != null, "a vila é fundada");
            Villager villager = villager(helper, 4.5, 5.5);
            HouseData house = null;
            net.villagercivilization.request.Requests.housingRequests = true;
            try {
                net.villagercivilization.settlement.Villages.assign(level, villager, false);
                CitizenProfile roofless = Citizens.resolve(level, villager);
                net.villagercivilization.request.RequestData request =
                        net.villagercivilization.request.Requests.generate(registry, village, level.getRandom(), now).orElse(null);
                helper.assertTrue(request != null, "a vila com gente sem casa pede alguma coisa");
                helper.assertValueEqual(request.kind(), net.villagercivilization.request.RequestData.Kind.BUILD, "e o que pede é uma casa");
                helper.assertValueEqual(request.requester(), roofless.id(), "quem assina é quem está sem teto");
                helper.assertTrue(request.timeless(), "casa não tem prazo");
                helper.assertValueEqual(net.villagercivilization.request.Requests.accept(level, player, request),
                        net.villagercivilization.request.Requests.Result.OK, "aceitar");
                helper.assertValueEqual(net.villagercivilization.request.Requests.deliver(level, player, request),
                        net.villagercivilization.request.Requests.Result.MISSING, "sem escritura, a casa ainda não conta");

                BlockPos head = helper.absolutePos(new BlockPos(2, 1, 1));
                ItemStack deed = new ItemStack(VillageContent.HOUSE_INVITATION);
                Invitations.useOnBed(player, level, head, level.getBlockState(head), deed);
                house = Invitations.boundHouse(deed).flatMap(registry::findHouse).orElse(null);
                helper.assertTrue(house != null && house.valid(), "a escritura é lavrada");
                // Dito na conversa, vale como entregar no quadro.
                net.villagercivilization.social.Dialogue.deliverTasks(player, level, roofless);
                helper.assertValueEqual(request.state(), net.villagercivilization.request.RequestData.State.DONE, "o pedido é cumprido");
                helper.assertValueEqual(house.residents(), List.of(roofless.id()), "e quem pediu mora na casa nova");
            } finally {
                net.villagercivilization.request.Requests.housingRequests = false;
                for (int z = 1; z <= 2; z++) {
                    helper.setBlock(2, 1, z, Blocks.AIR);
                    helper.setBlock(1, 1, z, Blocks.AIR);
                }
                if (house != null) {
                    Housing.rescan(level, house);
                }
                registry.findVillage(village.id()).ifPresent(left -> net.villagercivilization.settlement.Villages.dissolve(registry, left));
                net.villagercivilization.request.Requests.expire(registry, now);
                villager.discard();
                player.discard();
            }
            helper.succeed();
        });
    }

    /** Dois amigos se casam e moram juntos; o filho nasce enquanto há cama, com sobrenome, pais e casa. */
    @GameTest(maxTicks = 120)
    public void familyGrowsWhileThereAreBeds(GameTestHelper helper) {
        buildHouse(helper, 3);
        ServerLevel level = helper.getLevel();
        HousingGameTest.afterLight(helper, () -> {
            CitizenRegistry registry = CitizenRegistry.get(level.getServer());
            HouseData house = Housing.register(level, helper.absolutePos(REGISTER), null);
            helper.assertTrue(house.valid(), "a casa deveria valer");

            Villager first = villager(helper, 4.5, 3.5, Gender.MALE);
            Villager second = villager(helper, 4.5, 5.5, Gender.FEMALE);
            CitizenProfile a = Citizens.resolve(level, first);
            CitizenProfile b = Citizens.resolve(level, second);
            helper.assertTrue(Housing.moveIn(registry, a, house), "o primeiro recebe a casa");

            // Dois homens não se casam, por mais amigos que sejam.
            Villager other = villager(helper, 5.5, 4.5, Gender.MALE);
            CitizenProfile c = Citizens.resolve(level, other);
            a.social().addRelation(c.id(), Families.MARRIAGE_RELATION);
            c.social().addRelation(a.id(), Families.MARRIAGE_RELATION);
            helper.assertTrue(!Families.tryMarry(level, a, c), "só se casam homem e mulher");
            helper.assertTrue(first.getBreedOffspring(level, other) == null, "e sem casal não há filho");
            other.discard();

            // Ainda não são amigos o bastante.
            helper.assertTrue(!Families.tryMarry(level, a, b), "sem amizade não há casamento");
            a.social().addRelation(b.id(), Families.MARRIAGE_RELATION);
            b.social().addRelation(a.id(), Families.MARRIAGE_RELATION);
            helper.assertTrue(Families.tryMarry(level, a, b), "amigos solteiros se casam");
            helper.assertTrue(a.home().partner().filter(b.id()::equals).isPresent(), "a é casado com b");
            helper.assertTrue(b.home().partner().filter(a.id()::equals).isPresent(), "b é casado com a");
            helper.assertValueEqual(a.surname(), b.surname(), "sobrenome da família");
            helper.assertValueEqual(second.getCustomName().getString(), b.fullName(), "nome à vista depois do casamento");
            helper.assertValueEqual(house.residents().size(), 2, "os dois moram juntos");

            // O jogo põe os dois para ter um filho: há uma cama livre, então nasce.
            Villager child = first.getBreedOffspring(level, second);
            helper.assertTrue(child != null, "com cama livre o filho nasce");
            CitizenProfile baby = registry.find(child.getAttached(Citizens.CITIZEN_ID)).orElse(null);
            helper.assertTrue(baby != null, "a criança já nasce registrada");
            helper.assertValueEqual(baby.surname(), a.surname(), "sobrenome da criança");
            helper.assertValueEqual(baby.ageYears(level.getGameTime()), 0, "idade da criança");
            helper.assertTrue(baby.home().parents().containsAll(List.of(a.id(), b.id())), "pais anotados");
            helper.assertTrue(a.home().children().contains(baby.id()) && b.home().children().contains(baby.id()), "filho anotado nos pais");
            helper.assertValueEqual(house.residents().size(), 3, "a criança mora com os pais");
            helper.assertTrue(Families.areKin(a, baby), "pai e filho são parentes");

            // A casa encheu: o próximo filho não nasce.
            helper.assertTrue(first.getBreedOffspring(level, second) == null, "sem cama livre não nasce");
            helper.assertValueEqual(house.residents().size(), 3, "a casa continua com três");

            first.discard();
            second.discard();
            helper.succeed();
        });
    }

    /** O aldeão que o jogo fez crescer passa a ser adulto no registro. */
    @GameTest(maxTicks = 120)
    public void growingUpComesOfAge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Villager child = EntityTypes.VILLAGER.create(level, EntitySpawnReason.MOB_SUMMONED);
        helper.assertTrue(child != null, "deveria criar o aldeão");
        child.setPos(helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        child.setNoAi(true);
        child.setAge(-24000);
        level.addFreshEntity(child);

        CitizenProfile profile = Citizens.resolve(level, child);
        helper.assertTrue(!profile.isAdult(level.getGameTime()), "nasce criança no registro");
        child.setAge(0);
        Citizens.resolve(level, child);
        helper.assertValueEqual(profile.ageYears(level.getGameTime()), CitizenProfile.ADULT_AGE, "idade ao virar adulto");
        child.discard();
        helper.succeed();
    }

    /** A casa de vila é reconhecida pela cama do aldeão; registrá-la depois absorve a reconhecida. */
    @GameTest(maxTicks = 120)
    public void villageHouseIsRecognizedByBed(GameTestHelper helper) {
        buildHouse(helper, 2);
        ServerLevel level = helper.getLevel();
        HousingGameTest.afterLight(helper, () -> {
            CitizenRegistry registry = CitizenRegistry.get(level.getServer());
            BlockPos bed = helper.absolutePos(new BlockPos(2, 1, 1));
            Villager villager = villager(helper, 4.5, 4.5);
            villager.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), bed));

            helper.assertTrue(Housing.settle(level, villager), "o aldeão com cama deveria ficar com casa");
            CitizenProfile profile = Citizens.resolve(level, villager);
            HouseData recognized = Housing.houseOf(registry, profile).orElseThrow();
            helper.assertTrue(!recognized.registered(), "a casa foi reconhecida, não registrada");
            helper.assertValueEqual(recognized.capacity(), 2, "camas da casa reconhecida");
            helper.assertTrue(Housing.houseWithBed(level, bed).filter(house -> house == recognized).isPresent(), "a casa é a da cama");

            HouseData registered = Housing.register(level, helper.absolutePos(REGISTER), null);
            helper.assertTrue(registered.registered() && registered.valid(), "a casa registrada vale");
            helper.assertTrue(registry.findHouse(recognized.id()).isEmpty(), "a reconhecida foi absorvida");
            helper.assertValueEqual(registered.residents(), List.of(profile.id()), "o morador passou para a registrada");
            helper.assertTrue(Beds.sleepsIn(level, villager, registered), "a cama dele continua a mesma");
            villager.discard();
            helper.succeed();
        });
    }

    /** O convite: precisa de amizade, de cama para a família toda, e dá ao morador uma cama da casa. */
    @GameTest(maxTicks = 120)
    public void invitationMovesTheWholeFamilyOrNobody(GameTestHelper helper) {
        buildHouse(helper, 2);
        ServerLevel level = helper.getLevel();
        HousingGameTest.afterLight(helper, () -> {
            ServerPlayer player = helper.makeMockServerPlayerInLevel();
            HouseData house = Housing.register(level, helper.absolutePos(REGISTER), player);
            helper.assertTrue(house.valid(), "a casa deveria valer");

            ItemStack invitation = new ItemStack(VillageContent.HOUSE_INVITATION);
            Villager single = villager(helper, 4.5, 4.5);
            helper.assertValueEqual(Invitations.use(player, level, single, invitation), Invitations.Answer.UNBOUND, "convite sem casa");
            Invitations.bind(invitation, house);
            helper.assertTrue(Invitations.boundHouse(invitation).filter(house.id()::equals).isPresent(), "o convite guarda a casa");

            CitizenProfile loner = Citizens.resolve(level, single);
            helper.assertValueEqual(Invitations.invite(level, player, single, house.id()), Invitations.Answer.NOT_FRIENDLY, "sem amizade");
            loner.setReputation(player.getUUID(), 30);
            helper.assertValueEqual(Invitations.invite(level, player, single, house.id()), Invitations.Answer.ACCEPTED, "amigo aceita");
            helper.assertValueEqual(house.residents(), List.of(loner.id()), "o convidado mora na casa");
            helper.assertTrue(Beds.sleepsIn(level, single, house), "e dorme numa cama dela");
            helper.assertValueEqual(Invitations.invite(level, player, single, house.id()), Invitations.Answer.ALREADY_HOME, "já mora lá");

            // Um casal: sobra uma cama só, então ninguém se muda.
            Villager husband = villager(helper, 3.5, 5.5, Gender.MALE);
            Villager wife = villager(helper, 5.5, 3.5, Gender.FEMALE);
            CitizenProfile a = Citizens.resolve(level, husband);
            CitizenProfile b = Citizens.resolve(level, wife);
            Families.marry(level, a, b);
            a.setReputation(player.getUUID(), 30);
            b.setReputation(player.getUUID(), -30);
            helper.assertValueEqual(Invitations.invite(level, player, husband, house.id()), Invitations.Answer.FAMILY_OBJECTS, "o cônjuge é hostil");
            b.setReputation(player.getUUID(), 0);
            helper.assertValueEqual(Invitations.invite(level, player, husband, house.id()), Invitations.Answer.NO_ROOM, "não cabe a família");
            helper.assertValueEqual(house.residents().size(), 1, "ninguém da família entrou");
            helper.assertTrue(a.home().house().isEmpty() && b.home().house().isEmpty(), "o casal continua sem casa");

            single.discard();
            husband.discard();
            wife.discard();
            player.discard();
            helper.succeed();
        });
    }
}
