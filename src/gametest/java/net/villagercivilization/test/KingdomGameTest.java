package net.villagercivilization.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.IdentityGenerator;
import net.villagercivilization.citizen.VitalState;
import net.villagercivilization.economy.Economy;
import net.villagercivilization.housing.Housing;
import net.villagercivilization.kingdom.KingdomData;
import net.villagercivilization.kingdom.Kingdoms;
import net.villagercivilization.kingdom.Relation;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.road.Bandits;
import net.villagercivilization.road.Roads;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;
import net.villagercivilization.trade.Shipment;
import net.villagercivilization.trade.Trade;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A 0.8: reinos, diplomacia e comércio entre vilas. Tudo no registro, sem entidades nem blocos. */
public class KingdomGameTest {

    /** As vilas e os cidadãos de um teste, para desfazer tudo no fim. */
    private static final class World implements AutoCloseable {
        final CitizenRegistry registry;
        final String dimension;
        final BlockPos origin;
        final long now;
        final List<VillageData> villages = new ArrayList<>();
        final List<CitizenProfile> people = new ArrayList<>();

        World(GameTestHelper helper) {
            ServerLevel level = helper.getLevel();
            this.registry = CitizenRegistry.get(level.getServer());
            this.dimension = Housing.dimensionOf(level);
            this.origin = helper.absolutePos(BlockPos.ZERO);
            this.now = level.getGameTime();
        }

        /** Uma vila minúscula, só no registro, a {@code east} blocos daqui. */
        VillageData village(String name, int east, Optional<UUID> founder) {
            VillageData village = new VillageData(UUID.randomUUID(), name, dimension, origin.offset(east, 0, 5000).asLong(), 2, true, founder, "", now);
            registry.addVillage(village);
            villages.add(village);
            return village;
        }

        CitizenProfile citizen(VillageData village, String profession) {
            CitizenProfile profile = IdentityGenerator.generate(UUID.randomUUID(), false, profession, now);
            profile.home().setVillage(Optional.of(village.id()));
            registry.add(profile);
            people.add(profile);
            return profile;
        }

        @Override
        public void close() {
            people.forEach(person -> person.setState(VitalState.DEAD));
            for (VillageData village : villages) {
                registry.findVillage(village.id()).ifPresent(left -> Villages.dissolve(registry, left));
            }
            for (Shipment shipment : registry.shipments()) {
                if (villages.stream().anyMatch(village -> village.id().equals(shipment.to()) || village.id().equals(shipment.from()))) {
                    registry.removeShipment(shipment.id());
                }
            }
            Kingdoms.prune(registry);
        }
    }

    @GameTest(maxTicks = 20)
    public void kingdomsFormAndRelate(GameTestHelper helper) {
        try (World world = new World(helper)) {
            CitizenRegistry registry = world.registry;
            long now = world.now;
            UUID player = UUID.randomUUID();
            VillageData aurora = world.village("Aurora", 0, Optional.empty());
            VillageData hamlet = world.village("Vilarejo", 300, Optional.empty());
            VillageData free = world.village("Livre", 600, Optional.empty());
            VillageData bruma = world.village("Bruma", 900, Optional.of(player));

            // ------------------------------------------------------ a vila grande funda um reino
            for (int n = 0; n < Kingdoms.FOUNDING_POPULATION - 1; n++) {
                world.citizen(aurora, "minecraft:farmer");
            }
            world.citizen(hamlet, "minecraft:farmer");
            Kingdoms.daily(registry, aurora, now);
            helper.assertTrue(aurora.kingdom().isEmpty(), "com sete habitantes, ainda é independente");
            CitizenProfile elder = world.citizen(aurora, "minecraft:librarian");
            elder.setBirthTime(now - 100_000_000L);
            CitizenProfile guard = world.citizen(aurora, "villagercivilization:village_guard");
            guard.setBirthTime(now - 200_000_000L);
            Kingdoms.daily(registry, aurora, now);
            KingdomData realm = Kingdoms.kingdomOf(registry, aurora).orElseThrow();
            helper.assertValueEqual(realm.capital(), aurora.id(), "a vila que fundou é a capital");
            helper.assertFalse(realm.name().isBlank(), "o reino ganha um nome");
            helper.assertValueEqual(realm.ruler(), Optional.of(elder.id()), "governa o adulto mais velho que não é guarda");

            // ------------------------------------------------------ a vizinha ligada entra; a isolada, não
            Kingdoms.daily(registry, hamlet, now);
            helper.assertTrue(hamlet.kingdom().isEmpty(), "sem ligação, a vila pequena continua independente");
            Roads.link(registry, aurora, hamlet, false, 300, List.of());
            Kingdoms.daily(registry, hamlet, now);
            Kingdoms.daily(registry, free, now);
            helper.assertValueEqual(hamlet.kingdom(), Optional.of(realm.id()), "com estrada até a capital, entra no reino");
            helper.assertTrue(free.kingdom().isEmpty(), "a isolada fica em terras livres");
            helper.assertValueEqual(Kingdoms.villagesOf(registry, realm), List.of(aurora, hamlet), "a capital vem na frente");
            helper.assertValueEqual(Kingdoms.between(registry, aurora, hamlet), Relation.ALLIANCE, "vilas do mesmo reino são aliadas");
            helper.assertValueEqual(Kingdoms.between(registry, aurora, free), Relation.NEUTRAL, "a independente é neutra com todas");

            // ------------------------------------------------------ dois reinos se conhecem
            KingdomData other = Kingdoms.found(registry, bruma, "Valoria", now);
            helper.assertValueEqual(other.name(), "Valoria", "o nome escolhido fica");
            helper.assertFalse(Kingdoms.generateName(7, java.util.Set.of()).isBlank(), "há nomes gerados");
            helper.assertFalse(realm.knows(other.id()), "ainda não se conhecem");
            hamlet.learn(bruma.id());
            Kingdoms.daily(registry, hamlet, now);
            helper.assertTrue(realm.knows(other.id()) && other.knows(realm.id()), "uma vila soube da outra: os reinos passam a ter relação");
            helper.assertValueEqual(Kingdoms.between(registry, aurora, bruma), Relation.NEUTRAL, "que começa neutra");

            // ------------------------------------------------------ rivalidade e hostilidade
            Kingdoms.adjust(registry, aurora, bruma, -40);
            helper.assertValueEqual(Kingdoms.between(registry, bruma, hamlet), Relation.RIVALRY, "a nota vale para os dois lados e para todas as vilas");
            helper.assertFalse(Kingdoms.hostileTo(registry, aurora, player), "rival ainda entra");
            Kingdoms.adjust(registry, aurora, bruma, -40);
            helper.assertValueEqual(Kingdoms.between(registry, aurora, bruma), Relation.HOSTILITY, "hostis");
            helper.assertTrue(Kingdoms.hostileTo(registry, aurora, player), "o fundador de uma vila inimiga é posto para fora");
            helper.assertFalse(Kingdoms.hostileTo(registry, aurora, UUID.randomUUID()), "um jogador qualquer, não");
            helper.assertFalse(Kingdoms.hostileTo(registry, free, player), "nem em terras livres");

            // Sem nada acontecer, a relação volta um ponto por dia para o neutro, uma vez só por dia.
            long tomorrow = now + Economy.DAY;
            Kingdoms.govern(registry, realm, tomorrow);
            Kingdoms.govern(registry, other, tomorrow);
            Kingdoms.govern(registry, realm, tomorrow);
            helper.assertValueEqual(realm.score(other.id()), -79, "um ponto por dia");
            helper.assertValueEqual(other.score(realm.id()), -79, "nos dois");

            // ------------------------------------------------------ sucessão
            elder.setState(VitalState.DEAD);
            Kingdoms.govern(registry, realm, tomorrow);
            helper.assertTrue(realm.ruler().isPresent() && !realm.ruler().equals(Optional.of(elder.id()))
                    && !realm.ruler().equals(Optional.of(guard.id())), "morto o governante, outro adulto da capital assume");
            Villages.dissolve(registry, aurora);
            Kingdoms.daily(registry, hamlet, tomorrow);
            helper.assertValueEqual(realm.capital(), hamlet.id(), "sem a capital, a maior vila que restou assume");
            Villages.dissolve(registry, hamlet);
            helper.assertTrue(registry.findKingdom(realm.id()).isEmpty(), "o reino sem vilas acaba");
            Kingdoms.govern(registry, other, tomorrow + Economy.DAY);
            helper.assertFalse(other.knows(realm.id()), "e os outros o esquecem");
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 20)
    public void villagesTradeAlongTheirLinks(GameTestHelper helper) {
        try (World world = new World(helper)) {
            CitizenRegistry registry = world.registry;
            long now = world.now;
            VillageData buyer = world.village("Fome", 0, Optional.empty());
            VillageData seller = world.village("Celeiro", 400, Optional.empty());
            world.citizen(buyer, "minecraft:librarian");
            world.citizen(buyer, "");
            world.citizen(seller, "minecraft:farmer");
            buyer.stock().take("minecraft:bread", 640);
            seller.stock().add("minecraft:bread", 52);
            seller.stock().add("minecraft:paper", 40);
            int bread = seller.stock().amount("minecraft:bread");

            // ------------------------------------------------------ o que falta e o que sobra
            helper.assertValueEqual(Trade.wants(registry, buyer, now).get(Trade.FOOD), 8, "falta comida: o dobro da reserva de dois");
            helper.assertValueEqual(Trade.wants(registry, buyer, now).get("minecraft:paper"), 12, "e papel para quatro dias do bibliotecário");
            helper.assertValueEqual(Trade.surplus(registry, seller, "minecraft:bread", now), bread - 4, "o vendedor guarda o dobro da reserva dele");
            helper.assertTrue(Trade.daily(registry, buyer, now).isEmpty(), "sem ligação não há comércio");

            // ------------------------------------------------------ a compra e a carga
            Roads.link(registry, buyer, seller, true, 400, List.of());
            Trade.Deal deal = Trade.daily(registry, buyer, now).orElseThrow();
            Shipment cargo = deal.shipment();
            helper.assertValueEqual(cargo.item(), "minecraft:bread", "a comida vem primeiro");
            helper.assertValueEqual(cargo.amount(), 8, "o que faltava");
            helper.assertValueEqual(cargo.cost(), 2, "barato, porque o vendedor tem muito");
            helper.assertValueEqual(buyer.stock().emeralds(), 22, "o comprador paga");
            helper.assertValueEqual(seller.stock().emeralds(), 26, "o vendedor recebe");
            helper.assertValueEqual(seller.stock().amount("minecraft:bread"), bread - 8, "os pães saem do vendedor");
            helper.assertValueEqual(buyer.stock().amount("minecraft:bread"), 0, "e ainda não chegaram");
            helper.assertValueEqual(cargo.arrival(), now + 400L * 2, "a carga leva o tempo do caminho por mar");

            // A falta que já está a caminho não é comprada de novo: a compra seguinte é o papel.
            Shipment paper = Trade.daily(registry, buyer, now).orElseThrow().shipment();
            helper.assertValueEqual(paper.item(), "minecraft:paper", "depois, o que o ofício gasta");
            helper.assertValueEqual(paper.amount(), 12, "papel para quatro dias");
            helper.assertTrue(Trade.daily(registry, buyer, now).isEmpty(), "nada mais falta");
            helper.assertValueEqual(Trade.inTransit(registry, buyer).size(), 2, "duas cargas a caminho");

            helper.assertValueEqual(Trade.deliver(registry, now), 0, "antes da hora, nada chega");
            // (as cargas de outros testes não contam aqui)
            Trade.deliver(registry, cargo.arrival());
            helper.assertValueEqual(buyer.stock().amount("minecraft:bread"), 8, "chegada a hora, os pães entram no estoque");
            helper.assertValueEqual(buyer.stock().amount("minecraft:paper"), 12, "e o papel");
            helper.assertTrue(Trade.inTransit(registry, buyer).isEmpty(), "sem cargas pendentes");

            // ------------------------------------------------------ o tesouro curto compra menos
            buyer.stock().take("minecraft:bread", 640);
            buyer.stock().takeEmeralds(buyer.stock().emeralds() - 1);
            Shipment small = Trade.daily(registry, buyer, now).orElseThrow().shipment();
            helper.assertTrue(small.cost() == 1 && small.amount() > 0 && small.amount() < 8, "com uma esmeralda, vem menos pão");
            buyer.stock().takeEmeralds(1);
            helper.assertTrue(Trade.daily(registry, buyer, now).isEmpty(), "sem esmeraldas, nada");
            Trade.deliver(registry, small.arrival());

            // ------------------------------------------------------ a diplomacia no comércio
            buyer.stock().take("minecraft:bread", 640);
            buyer.stock().addEmeralds(20);
            KingdomData north = Kingdoms.found(registry, buyer, "Norte", now);
            KingdomData south = Kingdoms.found(registry, seller, "Sul", now);
            Kingdoms.adjust(registry, north, south, -40);
            helper.assertTrue(Trade.daily(registry, buyer, now).isEmpty(), "reinos rivais não comerciam");
            Kingdoms.adjust(registry, north, south, 40);
            Trade.daily(registry, buyer, now).orElseThrow();
            helper.assertValueEqual(north.score(south.id()), Kingdoms.TRADE_BONUS, "cada carga melhora a relação");

            // ------------------------------------------------------ o roubo na estrada
            Roads.link(registry, buyer, seller, false, 400, List.of());
            long unlucky = now;
            while (!Bandits.ambushed(seller, buyer, unlucky)) {
                unlucky++;
            }
            int before = seller.stock().amount("minecraft:bread");
            int inTransit = Trade.inTransit(registry, buyer).size();
            Trade.Deal robbed = Trade.dispatch(registry, seller, buyer, "minecraft:bread", 4, 1, unlucky);
            helper.assertTrue(robbed.robbed(), "na estrada sem patrulha, a carga pode ser roubada");
            helper.assertValueEqual(seller.stock().amount("minecraft:bread"), before - 4, "os pães saíram");
            helper.assertValueEqual(Trade.inTransit(registry, buyer).size(), inTransit, "e não vão chegar");
            helper.assertTrue(buyer.links().raided() && seller.links().raided(), "as duas vilas ficam sabendo do assalto");
            helper.assertValueEqual(north.score(south.id()), Kingdoms.TRADE_BONUS + Kingdoms.RAID_PENALTY, "e a relação piora");
            Bandits.patrolled(registry, buyer, unlucky);
            helper.assertFalse(Trade.dispatch(registry, seller, buyer, "minecraft:bread", 4, 1, unlucky).robbed(), "patrulhada, a estrada é segura");
        }
        helper.succeed();
    }
}
