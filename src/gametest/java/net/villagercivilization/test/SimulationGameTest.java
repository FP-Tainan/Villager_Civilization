package net.villagercivilization.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.villagercivilization.Config;
import net.villagercivilization.VillagerCivilization;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.economy.Economy;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.request.RequestData;
import net.villagercivilization.request.Requests;
import net.villagercivilization.road.Roads;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * O plano de testes da seção 13 que cabe num teste de jogo: a vila descarregada por vários dias,
 * o pedido disputado por dois jogadores, e o custo de um dia com 1, 10 e 50 vilas lógicas.
 */
public class SimulationGameTest {

    private static final String[] JOBS = {"minecraft:farmer", "minecraft:farmer", "minecraft:librarian", "minecraft:cartographer",
            "minecraft:fisherman", "minecraft:butcher", "minecraft:toolsmith", "minecraft:mason", "minecraft:fletcher",
            "villagercivilization:village_guard", "", ""};

    /** A vila que ficou dez dias sem rodar recupera só o limite, uma vez, e ninguém se duplica. */
    @GameTest(maxTicks = 20)
    public void unloadedVillageCatchesUpWithoutDuplicating(GameTestHelper helper) {
        try (KingdomGameTest.World world = new KingdomGameTest.World(helper)) {
            CitizenRegistry registry = world.registry;
            VillageData village = world.village("Dormente", 0, Optional.empty());
            for (int n = 0; n < 3; n++) {
                world.citizen(village, "");
            }
            village.stock().add("minecraft:bread", 52);
            int food = village.stock().food();
            int citizens = registry.size();
            long today = world.now / Economy.DAY + 10;
            int limit = Config.get().maxCatchUpDays;

            helper.assertValueEqual(Economy.catchUp(registry, village, today, world.now), limit, "recupera só o limite de dias");
            helper.assertValueEqual(village.lastDay(), today, "e fica em dia: o resto se perde");
            helper.assertValueEqual(village.stock().food(), food - 3 * limit, "três pessoas comeram uma vez por dia recuperado");
            helper.assertValueEqual(Villages.members(registry, village).size(), 3, "os mesmos três moradores");
            helper.assertValueEqual(registry.size(), citizens, "ninguém foi criado nem duplicado");
            helper.assertValueEqual(Economy.catchUp(registry, village, today, world.now), 0, "em dia, nada roda de novo");
            helper.assertValueEqual(Economy.catchUp(registry, village, today - 5, world.now), 0, "nem o relógio anda para trás");
            helper.assertValueEqual(village.lastDay(), today, "o último dia continua o mesmo");
        }
        helper.succeed();
    }

    /** Dois jogadores e um pedido: só o primeiro aceita, só ele entrega, e a recompensa sai uma vez. */
    @GameTest(maxTicks = 20)
    public void contestedRequestPaysOnce(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer first = helper.makeMockServerPlayerInLevel();
        ServerPlayer second = helper.makeMockServerPlayerInLevel();
        try (KingdomGameTest.World world = new KingdomGameTest.World(helper)) {
            CitizenRegistry registry = world.registry;
            VillageData village = world.village("Disputa", 0, Optional.empty());
            world.citizen(village, "minecraft:librarian");
            village.stock().add("minecraft:bread", 52);
            BlockPos center = village.centerPos();
            first.setPos(center.getX() + 0.5, center.getY(), center.getZ() + 0.5);
            second.setPos(center.getX() + 0.5, center.getY(), center.getZ() + 0.5);

            RequestData request = Requests.generate(registry, village, level.getRandom(), world.now).orElseThrow();
            helper.assertValueEqual(request.kind(), RequestData.Kind.DELIVER, "o bibliotecário pede itens");
            int treasury = village.stock().emeralds();
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(request.target()));
            first.getInventory().add(new net.minecraft.world.item.ItemStack(item, request.amount()));
            second.getInventory().add(new net.minecraft.world.item.ItemStack(item, request.amount()));

            helper.assertValueEqual(Requests.accept(level, first, request), Requests.Result.OK, "o primeiro aceita");
            helper.assertValueEqual(Requests.accept(level, second, request), Requests.Result.NOT_OPEN, "o segundo chega tarde");
            helper.assertValueEqual(Requests.deliver(level, second, request), Requests.Result.NOT_YOURS, "e não entrega o pedido do outro");
            helper.assertValueEqual(Requests.abandon(level, second, request), Requests.Result.NOT_YOURS, "nem desiste por ele");
            helper.assertValueEqual(Requests.deliver(level, first, request), Requests.Result.OK, "o primeiro entrega");
            helper.assertValueEqual(Requests.deliver(level, first, request), Requests.Result.NOT_YOURS, "e não entrega duas vezes");
            helper.assertValueEqual(first.getInventory().countItem(Items.EMERALD), request.emeralds(), "a recompensa sai uma vez");
            helper.assertValueEqual(second.getInventory().countItem(Items.EMERALD), 0, "e só para quem cumpriu");
            helper.assertValueEqual(second.getInventory().countItem(item), request.amount(), "os itens do segundo ficam com ele");
            helper.assertValueEqual(village.stock().emeralds(), treasury, "o tesouro não paga de novo");
            Requests.expire(registry, world.now);
        } finally {
            first.discard();
            second.discard();
        }
        helper.succeed();
    }

    /**
     * O custo de um dia inteiro (economia, migração, política e comércio) com 1, 10 e 50 vilas
     * lógicas de doze habitantes, ligadas em fila. Os tempos vão para o log, marcados com VC-BENCH.
     * Roda depois dos outros testes: um tick longo no começo atrasa a luz das casas dos vizinhos.
     */
    @GameTest(maxTicks = 100)
    public void aDayOfFiftyVillagesIsCheap(GameTestHelper helper) {
        helper.runAfterDelay(40, () -> {
            measure(helper);
            helper.succeed();
        });
    }

    private static void measure(GameTestHelper helper) {
        for (int size : new int[]{1, 10, 50}) {
            try (KingdomGameTest.World world = new KingdomGameTest.World(helper)) {
                CitizenRegistry registry = world.registry;
                List<VillageData> villages = new ArrayList<>();
                for (int n = 0; n < size; n++) {
                    VillageData village = world.village("Bench " + n, n * 300, Optional.empty());
                    for (String job : JOBS) {
                        CitizenProfile citizen = world.citizen(village, job);
                        citizen.setNeeds(new net.villagercivilization.citizen.Needs(60, 80, 80, 80, 80));
                    }
                    // Umas com sobra e outras com falta, para haver o que comprar e vender.
                    village.stock().add("minecraft:bread", n % 2 == 0 ? 200 : 0);
                    village.stock().add("minecraft:paper", n % 3 == 0 ? 100 : 0);
                    if (n > 0) {
                        VillageData previous = villages.get(n - 1);
                        village.learn(previous.id());
                        previous.learn(village.id());
                        Roads.link(registry, previous, village, true, 300, List.of());
                    }
                    villages.add(village);
                }
                long today = world.now / Economy.DAY + 1;
                long worst = 0;
                long total = 0;
                int days = 5;
                for (int day = 0; day < days; day++) {
                    long start = System.nanoTime();
                    for (VillageData village : villages) {
                        Economy.catchUp(registry, village, today + day, world.now + day * Economy.DAY);
                    }
                    long spent = System.nanoTime() - start;
                    worst = Math.max(worst, spent);
                    total += spent;
                }
                double average = total / 1_000_000.0 / days;
                VillagerCivilization.LOGGER.info("VC-BENCH villages={} citizens={} day_avg_ms={} day_worst_ms={} shipments={} kingdoms={}", size,
                        size * JOBS.length, String.format(java.util.Locale.ROOT, "%.2f", average),
                        String.format(java.util.Locale.ROOT, "%.2f", worst / 1_000_000.0), registry.shipments().size(), registry.kingdoms().size());
                // No jogo as vilas rodam poucas por rodada; aqui é o custo de todas juntas, com um teto folgado
                // (a máquina de quem roda o teste varia): o que importa é o número no log.
                double perRound = average * Economy.VILLAGES_PER_ROUND / size;
                helper.assertTrue(average < 400.0, "o dia de " + size + " vilas custou " + average + " ms em média");
                helper.assertTrue(perRound < 25.0, "uma rodada de " + Economy.VILLAGES_PER_ROUND + " vilas custou " + perRound + " ms");
            }
        }
    }
}
