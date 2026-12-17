package net.villagercivilization.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.housing.Housing;
import net.villagercivilization.migration.Migration;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.request.RequestData;
import net.villagercivilization.request.Requests;
import net.villagercivilization.road.Bandits;
import net.villagercivilization.road.Roads;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** As estradas da 0.7: a conferência do caminho, o pedido de estrada, o porto, a patrulha e a viagem. */
public class RoadGameTest {

    /** A estrada vale quando liga as duas pontas; a ponte conta, o cascalho debaixo d'água não. */
    @GameTest(maxTicks = 20)
    public void roadMustReachBothEnds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // Um chão que não é estrada, para o cascalho não cair e a busca não achar nada por baixo.
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                helper.setBlock(x, 1, z, Blocks.GLASS);
            }
        }
        BlockPos from = helper.absolutePos(new BlockPos(0, 2, 3));
        BlockPos to = helper.absolutePos(new BlockPos(7, 2, 3));

        Roads.Survey nothing = new Roads.Survey(level, from, to, 1);
        nothing.step(10_000);
        helper.assertTrue(nothing.finished() && !nothing.complete() && nothing.noStart(), "sem estrada nenhuma, não há por onde começar");

        // Tijolo de pedra, uma curva de cascalho, e um buraco na coluna 5.
        for (int x = 0; x <= 2; x++) {
            helper.setBlock(x, 2, 3, Blocks.STONE_BRICKS);
        }
        helper.setBlock(3, 2, 4, Blocks.GRAVEL);
        helper.setBlock(4, 2, 4, Blocks.GRAVEL);
        helper.setBlock(6, 2, 3, Blocks.COBBLESTONE);
        helper.setBlock(7, 2, 3, Blocks.COBBLESTONE);
        Roads.Survey broken = new Roads.Survey(level, from, to, 1);
        broken.step(10_000);
        helper.assertTrue(broken.finished() && !broken.complete() && !broken.noStart(), "a estrada com buraco não liga");
        helper.assertValueEqual(broken.closest(), helper.absolutePos(new BlockPos(4, 2, 4)), "e para onde o buraco começa");

        // O cascalho afundado não fecha o buraco.
        helper.setBlock(5, 2, 4, Blocks.GRAVEL);
        helper.setBlock(5, 3, 4, Blocks.WATER);
        Roads.Survey sunk = new Roads.Survey(level, from, to, 1);
        sunk.step(10_000);
        helper.assertFalse(sunk.complete(), "cascalho debaixo d'água não é estrada");

        // A ponte de tábuas fecha.
        helper.setBlock(5, 3, 4, Blocks.AIR);
        helper.setBlock(5, 2, 4, Blocks.OAK_PLANKS);
        Roads.Survey whole = new Roads.Survey(level, from, to, 1);
        // Aos poucos, como no jogo: a conferência não acaba no primeiro passo.
        helper.assertFalse(whole.step(1), "um bloco por vez");
        whole.step(10_000);
        helper.assertTrue(whole.complete(), "com a ponte, a estrada liga");
        helper.assertValueEqual(whole.length(), 5, "cinco passos desde o alcance da origem, com as diagonais");
        List<Long> path = whole.path();
        helper.assertValueEqual(BlockPos.of(path.getFirst()), helper.absolutePos(new BlockPos(1, 3, 3)), "o caminho começa ao alcance da origem, acima do chão");
        helper.assertValueEqual(BlockPos.of(path.getLast()), helper.absolutePos(new BlockPos(6, 3, 3)), "e termina ao alcance do destino");
        helper.assertValueEqual(Migration.nextWaypoint(path, helper.absolutePos(new BlockPos(0, 3, 3))), Optional.of(BlockPos.of(path.get(1))),
                "o viajante vai para o ponto seguinte");
        helper.assertTrue(Migration.nextWaypoint(path, from.offset(500, 0, 0)).isEmpty(), "longe da estrada, não há para onde andar");
        helper.succeed();
    }

    /** O pedido de estrada, a viagem por ela, o assalto, a patrulha e o porto. */
    @GameTest(maxTicks = 20)
    public void villagesLinkByRoadAndBySea(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        String dimension = Housing.dimensionOf(level);
        long now = level.getGameTime();
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                helper.setBlock(x, 1, z, Blocks.GLASS);
            }
        }
        // Três vilas minúsculas, para caberem no teste: Alfa e Beta lado a lado, Gama só no registro, longe.
        BlockPos alphaPos = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos betaPos = helper.absolutePos(new BlockPos(6, 2, 6));
        VillageData alpha = new VillageData(UUID.randomUUID(), "Alfa", dimension, alphaPos.asLong(), 2, true, Optional.empty(), "", now);
        VillageData beta = new VillageData(UUID.randomUUID(), "Beta", dimension, betaPos.asLong(), 2, true, Optional.empty(), "", now);
        VillageData gamma = new VillageData(UUID.randomUUID(), "Gama", dimension, alphaPos.offset(900, 0, 0).asLong(), 2, true, Optional.empty(), "", now);
        List.of(alpha, beta, gamma).forEach(registry::addVillage);
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setPos(alphaPos.getX() + 0.5, alphaPos.getY(), alphaPos.getZ() + 0.5);
        Villager villager = HousingGameTest.villager(helper, 1.5, 1.5, null);
        Pillager pillager = EntityTypes.PILLAGER.create(level, EntitySpawnReason.EVENT);
        try {
            CitizenProfile citizen = Citizens.resolve(level, villager);
            citizen.home().setVillage(Optional.of(alpha.id()));
            alpha.stock().add("minecraft:bread", 64);

            // ------------------------------------------------------ sem ligação, a viagem é pelo mato
            helper.assertValueEqual(Roads.route(alpha, gamma), Roads.Route.WILD, "sem estrada nem porto");
            helper.assertValueEqual(Migration.travelTime(alpha, gamma), 900L * Migration.WILD_TICKS_PER_BLOCK, "pelo mato é mais lento");
            helper.assertTrue(Requests.generate(registry, alpha, level.getRandom(), now)
                    .filter(request -> request.kind() == RequestData.Kind.ROAD).isEmpty(), "ninguém pede estrada para uma vila que não conhece");
            Requests.active(registry, alpha).forEach(request -> request.setState(RequestData.State.CANCELLED));

            // ------------------------------------------------------ o pedido de estrada
            alpha.learn(beta.id());
            RequestData road = Requests.generate(registry, alpha, level.getRandom(), now).orElseThrow();
            helper.assertValueEqual(road.kind(), RequestData.Kind.ROAD, "a vila pede a estrada até a vila que conhece");
            helper.assertValueEqual(Requests.otherVillage(registry, road).orElse(null), beta, "até Beta");
            helper.assertTrue(road.timeless(), "sem prazo");
            helper.assertValueEqual(Requests.accept(level, player, road), Requests.Result.OK, "aceitar");
            helper.assertTrue(road.timeless(), "aceito, continua sem prazo");
            Requests.expire(registry, now + 10_000_000L);
            helper.assertValueEqual(road.state(), RequestData.State.ACCEPTED, "e não vence");

            helper.setBlock(1, 1, 1, Blocks.STONE_BRICKS);
            helper.assertValueEqual(Requests.deliver(level, player, road), Requests.Result.CHECKING, "a conferência começa");
            helper.assertValueEqual(Requests.deliver(level, player, road), Requests.Result.CHECKING, "e não começa duas vezes");
            helper.assertFalse(Roads.linked(alpha, beta), "ainda conferindo");
            Roads.runPending(level, 100_000);
            helper.assertValueEqual(Roads.route(alpha, beta), Roads.Route.ROAD, "conferida, a estrada liga as duas");
            helper.assertValueEqual(Roads.route(beta, alpha), Roads.Route.ROAD, "nos dois sentidos");
            helper.assertValueEqual(road.state(), RequestData.State.DONE, "o pedido é pago na hora");
            helper.assertTrue(player.getInventory().hasAnyMatching(stack -> stack.is(Items.EMERALD)), "com as esmeraldas");
            int length = alpha.links().to(beta.id()).orElseThrow().length();
            helper.assertValueEqual(Migration.travelTime(alpha, beta), (long) length * Migration.TICKS_PER_BLOCK, "pela estrada, o passo normal");
            helper.assertTrue(Requests.generate(registry, alpha, level.getRandom(), now)
                    .filter(request -> request.kind() == RequestData.Kind.ROAD).isEmpty(), "ligadas, não há mais estrada a pedir");
            Requests.active(registry, alpha).forEach(request -> request.setState(RequestData.State.CANCELLED));

            // ------------------------------------------------------ o assalto e a patrulha
            int calm = citizen.needs().safety();
            Bandits.ambush(registry, List.of(citizen), alpha, beta);
            helper.assertValueEqual(citizen.needs().safety(), calm - Bandits.FEAR, "o assaltado fica com medo");
            helper.assertTrue(alpha.links().raided() && beta.links().raided(), "as duas vilas ficam sabendo");
            RequestData patrol = Requests.generate(registry, alpha, level.getRandom(), now).orElseThrow();
            helper.assertValueEqual(patrol.kind(), RequestData.Kind.PATROL, "a vila pede patrulha");
            helper.assertValueEqual(Requests.accept(level, player, patrol), Requests.Result.OK, "aceitar a patrulha");
            // Um saqueador qualquer, longe de estrada, não conta; o de estrada conta.
            pillager.setPos(alphaPos.getX() + 0.5, alphaPos.getY() + 40, alphaPos.getZ() + 0.5);
            Requests.onKill(player, pillager);
            helper.assertValueEqual(patrol.progress(), 0, "longe da estrada não conta");
            pillager.addTag(Bandits.TAG);
            for (int n = 0; n < patrol.amount(); n++) {
                helper.assertValueEqual(Requests.deliver(level, player, patrol), Requests.Result.MISSING, "ainda falta");
                Requests.onKill(player, pillager);
            }
            helper.assertValueEqual(Requests.deliver(level, player, patrol), Requests.Result.OK, "patrulha concluída");
            helper.assertTrue(Bandits.safe(alpha, now) && !alpha.links().raided(), "as estradas de Alfa ficam seguras");
            helper.assertFalse(Bandits.ambushed(alpha, beta, now), "e ninguém é assaltado nelas");

            // ------------------------------------------------------ a viagem pela estrada
            Migration.Departure departure = Migration.depart(registry, List.of(citizen), alpha, beta, now);
            helper.assertValueEqual(departure.route(), Roads.Route.ROAD, "vai pela estrada");
            helper.assertFalse(departure.ambushed(), "estrada patrulhada");
            helper.assertFalse(Migration.reconcile(level, villager), "ainda está em Alfa");
            helper.assertTrue(villager.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET), "e sai andando pela estrada");
            villager.teleportTo(betaPos.getX() + 0.5, betaPos.getY(), betaPos.getZ() + 0.5);
            helper.assertTrue(Migration.reconcile(level, villager), "quem chega andando, chegou, mesmo antes da hora");
            helper.assertTrue(citizen.home().travel().isEmpty(), "a viagem acabou");

            // ------------------------------------------------------ o porto
            alpha.learn(gamma.id());
            BlockPos port = helper.absolutePos(new BlockPos(2, 2, 2));
            helper.assertValueEqual(Roads.portPlaced(level, alpha, port), Roads.PortResult.NO_WATER, "porto longe da água não vale");
            helper.setBlock(3, 2, 3, Blocks.WATER);
            helper.assertValueEqual(Roads.portPlaced(level, alpha, port), Roads.PortResult.OK, "perto da água, vale");
            helper.assertValueEqual(Roads.portPlaced(level, alpha, port.above()), Roads.PortResult.HAS_PORT, "um porto por vila");
            helper.assertValueEqual(Roads.route(alpha, gamma), Roads.Route.WILD, "só um porto não liga");
            gamma.links().setPort(Optional.of(gamma.center()));
            helper.assertValueEqual(Roads.connectPorts(registry, alpha), 1, "com porto nas duas, ligam-se por mar");
            helper.assertValueEqual(Roads.route(gamma, alpha), Roads.Route.SEA, "por mar");
            helper.assertValueEqual(Migration.travelTime(alpha, gamma), 900L * Migration.SEA_TICKS_PER_BLOCK, "de barco é mais rápido");
            helper.assertValueEqual(Roads.route(alpha, beta), Roads.Route.ROAD, "a estrada continua valendo");
            Roads.portRemoved(level, port);
            helper.assertValueEqual(Roads.route(alpha, gamma), Roads.Route.WILD, "sem o porto, acabou a ligação por mar");
            helper.assertValueEqual(Roads.route(alpha, beta), Roads.Route.ROAD, "mas não a estrada");
        } finally {
            helper.setBlock(3, 2, 3, Blocks.AIR);
            villager.discard();
            pillager.discard();
            player.discard();
            Roads.clear();
            for (VillageData village : List.of(alpha, beta, gamma)) {
                registry.findVillage(village.id()).ifPresent(left -> Villages.dissolve(registry, left));
            }
            Requests.expire(registry, now);
        }
        helper.succeed();
    }
}
