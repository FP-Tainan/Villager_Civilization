package net.villagercivilization.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.citizen.Needs;
import net.villagercivilization.economy.Economy;
import net.villagercivilization.economy.VillageStock;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.request.RequestData;
import net.villagercivilization.request.Requests;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;

/** A economia da vila (0.6): produção por ofício, refeições, necessidades e o lastro dos pedidos. */
public class EconomyGameTest {

    private static final String BREAD = "minecraft:bread";

    private static CitizenProfile citizen(GameTestHelper helper, double x, double z, String profession) {
        Villager villager = EntityTypes.VILLAGER.create(helper.getLevel(), EntitySpawnReason.MOB_SUMMONED);
        helper.assertTrue(villager != null, "deveria criar o aldeão");
        villager.setPos(helper.absoluteVec(new Vec3(x, 1, z)));
        villager.setNoAi(true);
        helper.getLevel().addFreshEntity(villager);
        Villages.assign(helper.getLevel(), villager, false);
        CitizenProfile profile = Citizens.resolve(helper.getLevel(), villager);
        profile.setProfession(profession);
        return profile;
    }

    @GameTest(maxTicks = 20)
    public void villageProducesEatsAndPaysFromItsStock(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        BlockPos marker = helper.absolutePos(new BlockPos(1, 1, 1));
        player.setPos(marker.getX() + 0.5, marker.getY(), marker.getZ() + 2.5);
        long now = level.getGameTime();

        VillageData village = Villages.found(level, marker, player, "").village();
        helper.assertTrue(village != null, "a vila é fundada");
        try {
            VillageStock stock = village.stock();
            helper.assertValueEqual(stock.amount(BREAD), VillageStock.STARTING_BREAD, "pão inicial");
            helper.assertValueEqual(stock.emeralds(), VillageStock.STARTING_EMERALDS, "tesouro inicial");

            CitizenProfile farmer = citizen(helper, 2.5, 2.5, "minecraft:farmer");
            CitizenProfile librarian = citizen(helper, 3.5, 2.5, "minecraft:librarian");

            // ------------------------------------------------------ um dia comum
            // O fazendeiro faz 4 pães; o bibliotecário, sem papel, fica parado; os dois comem.
            Economy.DayReport first = Economy.day(registry, village, now);
            helper.assertValueEqual(first.workers(), 1, "quem trabalhou");
            helper.assertValueEqual(first.idle(), 1, "quem ficou sem material");
            helper.assertValueEqual(first.fed(), 2, "quem comeu");
            helper.assertValueEqual(stock.amount(BREAD), VillageStock.STARTING_BREAD + 4 - 2, "pão depois do dia");
            helper.assertValueEqual(stock.emeralds(), VillageStock.STARTING_EMERALDS, "o tesouro não mudou");

            // Com papel, o bibliotecário faz um livro e rende uma esmeralda.
            stock.add("minecraft:paper", 3);
            Economy.DayReport second = Economy.day(registry, village, now);
            helper.assertValueEqual(second.workers(), 2, "os dois trabalharam");
            helper.assertValueEqual(stock.amount("minecraft:paper"), 0, "o papel foi gasto");
            helper.assertValueEqual(stock.amount("minecraft:book"), 1, "um livro");
            helper.assertValueEqual(stock.emeralds(), VillageStock.STARTING_EMERALDS + 1, "o livro rendeu");

            // Sem casa, a energia cai; sem guarda, a segurança cai; a satisfação vai atrás.
            helper.assertValueEqual(farmer.needs().hunger(), 100, "bem alimentado");
            helper.assertValueEqual(farmer.needs().energy(), 80, "dois dias sem cama");
            helper.assertValueEqual(farmer.needs().safety(), 70, "dois dias sem guarda");
            helper.assertTrue(farmer.needs().satisfaction() < 100, "a satisfação caiu");

            // ------------------------------------------------------ fome
            // Sem ofício que faça comida e sem estoque, ninguém come, e a alimentação cai.
            farmer.setProfession("minecraft:none");
            stock.take(BREAD, VillageStock.LIMIT);
            Economy.DayReport hungry = Economy.day(registry, village, now);
            helper.assertValueEqual(hungry.unfed(), 2, "ninguém comeu");
            helper.assertValueEqual(farmer.needs().hunger(), 80, "um dia sem comer");

            // Com fome de verdade, o fazendeiro rende a metade.
            farmer.setProfession("minecraft:farmer");
            farmer.setNeeds(new Needs(10, 100, 100, 100, 100));
            librarian.setNeeds(new Needs(100, 100, 100, 100, 100));
            Economy.day(registry, village, now);
            helper.assertValueEqual(stock.amount(BREAD), 0, "os 2 pães do dia foram comidos");
            helper.assertValueEqual(farmer.needs().hunger(), 35, "comeu, e melhorou");

            // ------------------------------------------------------ o lastro dos pedidos
            // Com menos comida que a reserva, a vila pede pão, e separa a recompensa do tesouro.
            int treasury = stock.emeralds();
            RequestData request = Requests.generate(registry, village, level.getRandom(), now).orElse(null);
            helper.assertTrue(request != null && request.reason().equals(Requests.RESERVE), "a vila pede comida");
            helper.assertValueEqual(request.target(), BREAD, "o que ela pede");
            helper.assertValueEqual(request.amount(), 16, "quanto");
            helper.assertValueEqual(request.emeralds(), 6, "recompensa");
            helper.assertValueEqual(stock.emeralds(), treasury - 6, "a recompensa saiu do tesouro");

            // Vencido, a recompensa volta.
            Requests.expire(registry, request.deadline());
            helper.assertValueEqual(stock.emeralds(), treasury, "a recompensa voltou");

            // Entregue, o pão entra no estoque e a recompensa vai para o jogador.
            RequestData again = Requests.generate(registry, village, level.getRandom(), now).orElseThrow();
            helper.assertValueEqual(again.reason(), Requests.RESERVE, "pede de novo");
            player.getInventory().add(new ItemStack(Items.BREAD, 16));
            Requests.accept(level, player, again);
            helper.assertValueEqual(Requests.deliver(level, player, again), Requests.Result.OK, "entrega");
            helper.assertValueEqual(stock.amount(BREAD), 16, "o pão entrou no estoque");
            helper.assertValueEqual(stock.emeralds(), treasury - 6, "o tesouro pagou");

            // Um tesouro vazio só promete o que tem: a amizade.
            stock.takeEmeralds(Integer.MAX_VALUE);
            RequestData poor = Requests.generate(registry, village, level.getRandom(), now).orElseThrow();
            helper.assertValueEqual(poor.emeralds(), 0, "sem esmeraldas para prometer");

            for (var entity : level.getAllEntities()) {
                if (entity instanceof Villager villager && Citizens.find(level, villager)
                        .filter(profile -> profile.id().equals(farmer.id()) || profile.id().equals(librarian.id())).isPresent()) {
                    villager.discard();
                }
            }
        } finally {
            registry.findVillage(village.id()).ifPresent(left -> Villages.dissolve(registry, left));
            Requests.expire(registry, now);
            player.discard();
        }
        helper.succeed();
    }
}
