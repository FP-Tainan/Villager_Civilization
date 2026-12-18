package net.villagercivilization.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Items;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.citizen.Needs;
import net.villagercivilization.citizen.Travel;
import net.villagercivilization.economy.Economy;
import net.villagercivilization.housing.HouseData;
import net.villagercivilization.housing.Housing;
import net.villagercivilization.migration.Exploration;
import net.villagercivilization.migration.Migration;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.request.RequestData;
import net.villagercivilization.request.Requests;
import net.villagercivilization.road.Roads;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;

import java.util.Optional;

/** A 0.7: descoberta de vilas, migração por fome com viagem virtual, e o pedido de descoberta. */
public class MigrationGameTest {

    @GameTest(maxTicks = 120)
    public void hungryFamilyMovesToAKnownVillage(GameTestHelper helper) {
        HousingGameTest.buildHouse(helper, 2);
        ServerLevel level = helper.getLevel();
        // a luz da tocha leva alguns ticks para se espalhar
        HousingGameTest.afterLight(helper, () -> {
            CitizenRegistry registry = CitizenRegistry.get(level.getServer());
            ServerPlayer player = helper.makeMockServerPlayerInLevel();
            BlockPos here = helper.absolutePos(new BlockPos(4, 1, 4));
            player.setPos(here.getX() + 0.5, here.getY(), here.getZ() + 0.5);
            long now = level.getGameTime();

            // Fartura é a vila daqui, com uma casa de verdade. Penúria e Lonjura só existem no registro,
            // longe de qualquer pedaço carregado do mundo.
            VillageData plenty = Villages.found(level, here, player, "Fartura").village();
            VillageData famine = Villages.found(level, here.offset(400, 0, 0), null, "Penuria").village();
            VillageData far = Villages.found(level, here.offset(0, 0, 800), null, "Lonjura").village();
            helper.assertTrue(plenty != null && famine != null && far != null, "as três vilas são fundadas");
            Villager villager = HousingGameTest.villager(helper, 4.5, 4.5, null);
            try {
                HouseData house = Housing.register(level, helper.absolutePos(new BlockPos(6, 1, 6)), null);
                helper.assertTrue(house.valid(), "a casa de Fartura vale");

                // O aldeão está aqui de corpo, mas no registro é de Penúria.
                CitizenProfile citizen = Citizens.resolve(level, villager);
                citizen.home().setVillage(Optional.of(famine.id()));
                citizen.setProfession("minecraft:cartographer");
                citizen.setNeeds(new Needs(10, 100, 100, 100, 100));

                // ------------------------------------------------------ sem conhecer, ninguém vai
                helper.assertTrue(Migration.consider(registry, famine, now).isEmpty(), "Penúria não conhece vila nenhuma");

                // ------------------------------------------------------ o cartógrafo descobre a mais próxima
                famine.stock().add("minecraft:paper", 2);
                famine.stock().take("minecraft:bread", 640);
                Economy.DayReport day = Economy.day(registry, famine, now);
                helper.assertTrue(day.discovered().filter(found -> found == plenty).isPresent(), "o cartógrafo acha Fartura, a mais próxima");
                helper.assertTrue(famine.knows(plenty.id()) && plenty.knows(famine.id()), "as duas passam a se conhecer");
                helper.assertFalse(famine.knows(far.id()), "Lonjura continua desconhecida");
                helper.assertValueEqual(day.unfed(), 1, "não havia o que comer");

                // ------------------------------------------------------ a fome o leva embora
                citizen.setNeeds(new Needs(10, 100, 100, 100, 100));
                Migration.Departure departure = Migration.consider(registry, famine, now).orElse(null);
                helper.assertTrue(departure != null && departure.destination() == plenty, "a família vai para Fartura");
                helper.assertValueEqual(departure.arrival(), now + 400L * Migration.WILD_TICKS_PER_BLOCK, "sem estrada, a viagem é pelo mato, mais lenta");
                helper.assertValueEqual(citizen.home().village(), Optional.of(plenty.id()), "no registro, já é de Fartura");
                // A casa reservada é uma de Fartura (os testes vizinhos podem ter deixado outras no território).
                HouseData reserved = Housing.houseOf(registry, citizen).orElse(null);
                helper.assertTrue(reserved != null && reserved.residents().contains(citizen.id()), "com uma casa reservada");
                helper.assertTrue(plenty.contains(reserved.dimension(), BlockPos.of(reserved.anchor())), "a casa é de Fartura");
                helper.assertTrue(Villages.members(registry, famine).isEmpty(), "Penúria ficou vazia");
                helper.assertTrue(Migration.consider(registry, plenty, now).isEmpty(), "quem está em viagem não parte de novo");

                // Fora da vila de destino e antes da hora, a entidade fica onde está; chegada a hora, vai para a vila nova.
                villager.teleportTo(here.getX() + 60.5, here.getY(), here.getZ() + 0.5);
                helper.assertFalse(Migration.reconcile(level, villager), "ainda não chegou");
                helper.assertTrue(citizen.home().travel().isPresent(), "segue em viagem");
                citizen.home().setTravel(Optional.of(new Travel(plenty.id(), now)));
                helper.assertTrue(Migration.reconcile(level, villager), "chegou");
                helper.assertTrue(citizen.home().travel().isEmpty(), "a viagem acabou");
                BlockPos arrived = villager.blockPosition();
                helper.assertTrue(Math.abs(arrived.getX() - here.getX()) <= 2 && Math.abs(arrived.getZ() - here.getZ()) <= 2,
                        "a entidade está no centro de Fartura");

                // ------------------------------------------------------ o pedido de descoberta
                // (com Penúria já ligada por estrada, para a vila não pedir a estrada antes)
                // (o censo, que roda de tempos em tempos, pode ter devolvido ao registro o ofício do corpo, que não tem nenhum)
                citizen.setProfession("minecraft:cartographer");
                Roads.link(registry, plenty, famine, false, 400, java.util.List.of());
                RequestData request = Requests.generate(registry, plenty, level.getRandom(), now).orElseThrow();
                for (int tries = 0; tries < 80 && request.kind() != RequestData.Kind.DISCOVER; tries++) {
                    request.setState(RequestData.State.CANCELLED);
                    request = Requests.generate(registry, plenty, level.getRandom(), now).orElseThrow();
                }
                helper.assertValueEqual(request.kind(), RequestData.Kind.DISCOVER, "o cartógrafo pede uma descoberta");
                helper.assertValueEqual(Requests.accept(level, player, request), Requests.Result.OK, "aceitar");
                helper.assertValueEqual(Requests.deliver(level, player, request), Requests.Result.MISSING, "sem ter visitado nada novo");
                famine.visit(player.getUUID());
                helper.assertValueEqual(Requests.have(registry, player, request), 0, "Penúria já é conhecida: não conta");
                far.visit(player.getUUID());
                helper.assertValueEqual(Requests.have(registry, player, request), 1, "Lonjura conta");
                helper.assertValueEqual(Requests.deliver(level, player, request), Requests.Result.OK, "registrar a descoberta");
                helper.assertTrue(plenty.knows(far.id()) && far.knows(plenty.id()), "Fartura e Lonjura passam a se conhecer");
                helper.assertTrue(player.getInventory().hasAnyMatching(stack -> stack.is(Items.FILLED_MAP)), "o jogador ganha o mapa");
                helper.assertTrue(Exploration.nearestUnknown(registry, plenty).isEmpty(), "não há mais o que descobrir");
            } finally {
                villager.discard();
                for (VillageData village : new VillageData[]{plenty, famine, far}) {
                    registry.findVillage(village.id()).ifPresent(left -> Villages.dissolve(registry, left));
                }
                registry.houses().stream().filter(house -> house.anchor() == helper.absolutePos(new BlockPos(6, 1, 6)).asLong())
                        .toList().forEach(house -> registry.removeHouse(house.id()));
                Requests.expire(registry, now);
                player.discard();
            }
            helper.succeed();
        });
    }
}
