package net.villagercivilization;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.IdentityGenerator;
import net.villagercivilization.citizen.HomeState;
import net.villagercivilization.citizen.Travel;
import net.villagercivilization.economy.VillageStock;
import net.villagercivilization.kingdom.KingdomData;
import net.villagercivilization.kingdom.Relation;
import net.villagercivilization.trade.Shipment;
import net.villagercivilization.trade.Trade;
import net.villagercivilization.road.VillageLinks;
import net.villagercivilization.request.RequestData;
import net.villagercivilization.request.Requests;
import net.villagercivilization.settlement.SettlementTier;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.VillageNames;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Os modelos puros das vilas (0.4): nomes, categorias, território e formato salvo. */
class VillageModelTest {

    private static final UUID ENTITY = UUID.fromString("3f2a8c1e-5b7d-4e9a-a1c3-9d0e7f6b5a42");
    private static final String OVERWORLD = "minecraft:overworld";

    @Test
    void sameSeedAlwaysGivesTheSameName() {
        assertEquals(VillageNames.generate(42, List.of()), VillageNames.generate(42, List.of()));
        assertFalse(VillageNames.generate(42, List.of()).isBlank());
    }

    @Test
    void namesNeverRepeat() {
        Set<String> taken = new HashSet<>();
        for (int n = 0; n < 500; n++) {
            String name = VillageNames.generate(7, taken);
            assertTrue(taken.add(name), "nome repetido: " + name);
        }
    }

    @Test
    void playerNamesAreTidiedUp() {
        assertEquals("Vale do Teste", VillageNames.clean("  Vale   do  Teste "));
        assertEquals("", VillageNames.clean("   "));
        assertTrue(VillageNames.clean("x".repeat(100)).length() <= VillageNames.MAX_LENGTH);
    }

    @Test
    void tierFollowsPopulation() {
        assertEquals(SettlementTier.OUTPOST, SettlementTier.of(0));
        assertEquals(SettlementTier.OUTPOST, SettlementTier.of(3));
        assertEquals(SettlementTier.HAMLET, SettlementTier.of(4));
        assertEquals(SettlementTier.VILLAGE, SettlementTier.of(10));
        assertEquals(SettlementTier.TOWN, SettlementTier.of(25));
        assertEquals(SettlementTier.TOWN, SettlementTier.of(400));
    }

    /** O território é um círculo no plano: a altura não conta, a dimensão conta. */
    @Test
    void territoryIsACircleOnTheGround() {
        VillageData village = new VillageData(UUID.randomUUID(), "Vale Verde", OVERWORLD, new BlockPos(100, 64, 100).asLong(),
                48, false, Optional.empty(), "", 0);
        assertTrue(village.contains(OVERWORLD, new BlockPos(148, 64, 100)));
        assertTrue(village.contains(OVERWORLD, new BlockPos(100, -30, 100)));
        assertFalse(village.contains(OVERWORLD, new BlockPos(149, 64, 100)));
        assertFalse(village.contains(OVERWORLD, new BlockPos(140, 64, 140)));
        assertFalse(village.contains("minecraft:the_nether", new BlockPos(100, 64, 100)));
    }

    @Test
    void villageSavedFormatRoundTrips() {
        UUID founder = UUID.randomUUID();
        VillageData original = new VillageData(UUID.randomUUID(), "Pedra Alta", OVERWORLD, new BlockPos(-5, 70, 9).asLong(),
                64, true, Optional.of(founder), "Tainan", 1234);
        JsonElement json = VillageData.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        VillageData loaded = VillageData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(original.id(), loaded.id());
        assertEquals("Pedra Alta", loaded.name());
        assertEquals(original.center(), loaded.center());
        assertEquals(64, loaded.radius());
        assertTrue(loaded.marked());
        assertEquals(Optional.of(founder), loaded.founder());
        assertEquals("Tainan", loaded.founderName());
        assertEquals(1234, loaded.foundedAt());
        // O estoque e o dia da economia vão junto.
        assertEquals(VillageStock.STARTING_BREAD, loaded.stock().amount("minecraft:bread"));
        assertEquals(VillageStock.STARTING_EMERALDS, loaded.stock().emeralds());
        assertEquals(0, loaded.lastDay());
    }

    /** O que a vila sabe das outras, e quem a visitou, é salvo com ela; ela não "conhece" a si mesma. */
    @Test
    void villageRemembersWhatItKnows() {
        VillageData original = new VillageData(UUID.randomUUID(), "Vale Verde", OVERWORLD, 0L, 48, false, Optional.empty(), "", 0);
        UUID other = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        assertTrue(original.learn(other));
        assertFalse(original.learn(other));
        assertFalse(original.learn(original.id()));
        assertTrue(original.visit(player));
        assertFalse(original.visit(player));
        JsonElement json = VillageData.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        VillageData loaded = VillageData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(List.of(other), loaded.known());
        assertTrue(loaded.knows(other));
        assertTrue(loaded.visitedBy(player));

        HomeState home = new HomeState();
        home.setTravel(Optional.of(new Travel(other, 4321)));
        HomeState back = HomeState.CODEC.parse(JsonOps.INSTANCE, HomeState.CODEC.encodeStart(JsonOps.INSTANCE, home).getOrThrow()).getOrThrow();
        assertEquals(Optional.of(new Travel(other, 4321)), back.travel());
    }

    /** O reino, com as relações, e a carga em viagem são salvos; a vila lembra de que reino é. */
    @Test
    void kingdomsAndShipmentsAreSaved() {
        UUID capital = UUID.randomUUID();
        UUID rival = UUID.randomUUID();
        KingdomData original = new KingdomData(UUID.randomUUID(), "Eldoria", capital, Optional.of(UUID.randomUUID()), 100, Map.of(), 3);
        original.setScore(rival, -250);
        JsonElement json = KingdomData.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        KingdomData loaded = KingdomData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals("Eldoria", loaded.name());
        assertEquals(capital, loaded.capital());
        assertEquals(original.ruler(), loaded.ruler());
        assertEquals(Relation.MIN, loaded.score(rival));
        assertTrue(loaded.knows(rival));
        assertEquals(3, loaded.lastDay());

        assertEquals(Relation.ALLIANCE, Relation.of(50));
        assertEquals(Relation.NEUTRAL, Relation.of(49));
        assertEquals(Relation.NEUTRAL, Relation.of(-29));
        assertEquals(Relation.RIVALRY, Relation.of(-30));
        assertEquals(Relation.HOSTILITY, Relation.of(-70));
        assertTrue(Relation.NEUTRAL.trades());
        assertFalse(Relation.RIVALRY.trades());

        Shipment shipment = new Shipment(UUID.randomUUID(), capital, rival, "minecraft:bread", 8, 2, 4000);
        assertEquals(shipment, Shipment.CODEC.parse(JsonOps.INSTANCE, Shipment.CODEC.encodeStart(JsonOps.INSTANCE, shipment).getOrThrow()).getOrThrow());

        VillageData village = new VillageData(capital, "Vale Verde", OVERWORLD, 0L, 48, false, Optional.empty(), "", 0);
        assertTrue(village.kingdom().isEmpty());
        village.setKingdom(Optional.of(original.id()));
        VillageData back = VillageData.CODEC.parse(JsonOps.INSTANCE, VillageData.CODEC.encodeStart(JsonOps.INSTANCE, village).getOrThrow()).getOrThrow();
        assertEquals(Optional.of(original.id()), back.kingdom());

        // O preço: de tabela, mais caro na escassez, mais barato na fartura e entre aliados; nunca de graça.
        assertEquals(16, Trade.price("minecraft:iron_ingot", 16, 16, 16, Relation.NEUTRAL));
        assertEquals(24, Trade.price("minecraft:iron_ingot", 16, 16, 8, Relation.NEUTRAL));
        assertEquals(12, Trade.price("minecraft:iron_ingot", 16, 16, 32, Relation.NEUTRAL));
        assertEquals(13, Trade.price("minecraft:iron_ingot", 16, 16, 16, Relation.ALLIANCE));
        assertEquals(1, Trade.price("minecraft:stick", 1, 1, 100, Relation.ALLIANCE));
    }

    /** As estradas, o porto e a situação das estradas são salvos com a vila. */
    @Test
    void villageRemembersItsRoads() {
        VillageData original = new VillageData(UUID.randomUUID(), "Vale Verde", OVERWORLD, 0L, 48, false, Optional.empty(), "", 0);
        UUID byRoad = UUID.randomUUID();
        UUID bySea = UUID.randomUUID();
        original.links().put(new VillageLinks.Link(byRoad, false, 310, List.of(11L, 22L, 33L)));
        original.links().put(new VillageLinks.Link(bySea, true, 900, List.of()));
        original.links().setPort(Optional.of(77L));
        original.links().setRaided(true);
        original.links().setSafeUntil(5000);
        JsonElement json = VillageData.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        VillageLinks loaded = VillageData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().links();
        assertEquals(new VillageLinks.Link(byRoad, false, 310, List.of(11L, 22L, 33L)), loaded.to(byRoad).orElseThrow());
        assertTrue(loaded.to(bySea).orElseThrow().sea());
        assertEquals(Optional.of(77L), loaded.port());
        assertTrue(loaded.raided());
        assertEquals(5000, loaded.safeUntil());

        Travel travel = new Travel(bySea, 99, Optional.of(byRoad));
        assertEquals(travel, Travel.CODEC.parse(JsonOps.INSTANCE, Travel.CODEC.encodeStart(JsonOps.INSTANCE, travel).getOrThrow()).getOrThrow());
        assertEquals(RequestData.Kind.ROAD, RequestData.Kind.byId("road"));
        assertEquals(RequestData.Kind.PATROL, RequestData.Kind.byId("patrol"));
        assertEquals(RequestData.Kind.DELIVER, RequestData.Kind.byId("coisa de outra versão"));
    }

    /** O estoque tem limite, não fica negativo e serve primeiro a comida de que a pessoa gosta. */
    @Test
    void stockIsLimitedAndFeedsFavoritesFirst() {
        VillageStock stock = new VillageStock(Map.of(), 5);
        assertEquals(10, stock.add("minecraft:bread", 10));
        assertEquals(3, stock.add("minecraft:cake", 3));
        assertEquals(4, stock.add("minecraft:paper", 4));
        assertEquals(13, stock.food());
        assertEquals(VillageStock.LIMIT - 10, stock.add("minecraft:bread", 5000));
        assertEquals(4, stock.take("minecraft:paper", 9));
        assertFalse(stock.items().containsKey("minecraft:paper"));

        assertEquals("minecraft:cake", stock.eat(List.of("minecraft:apple", "minecraft:cake")));
        assertEquals("minecraft:bread", stock.eat(List.of("minecraft:apple")));
        assertEquals(2, stock.amount("minecraft:cake"));

        assertFalse(stock.takeAll(Map.of("minecraft:cake", 2, "minecraft:coal", 1)));
        assertEquals(2, stock.amount("minecraft:cake"));
        assertTrue(stock.takeAll(Map.of("minecraft:cake", 2)));
        assertEquals(3, stock.takeEmeralds(3));
        assertEquals(2, stock.takeEmeralds(10));
        assertEquals(0, stock.emeralds());

        VillageStock empty = new VillageStock(Map.of(), 0);
        assertEquals(null, empty.eat(List.of("minecraft:bread")));

        JsonElement json = VillageStock.CODEC.encodeStart(JsonOps.INSTANCE, stock).getOrThrow();
        VillageStock loaded = VillageStock.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(stock.items(), loaded.items());
    }

    @Test
    void requestSavedFormatRoundTrips() {
        UUID player = UUID.randomUUID();
        RequestData original = new RequestData(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), RequestData.Kind.SLAY,
                "minecraft:zombie", 10, 4, 16, 20, "village_guard", RequestData.State.ACCEPTED, Optional.of(player), 100, 48100);
        JsonElement json = RequestData.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        RequestData loaded = RequestData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(original.id(), loaded.id());
        assertEquals(RequestData.Kind.SLAY, loaded.kind());
        assertEquals(RequestData.State.ACCEPTED, loaded.state());
        assertEquals(4, loaded.progress());
        assertEquals(Optional.of(player), loaded.acceptedBy());
        assertEquals(48100, loaded.deadline());
        assertFalse(loaded.complete());
        loaded.setProgress(99);
        assertEquals(10, loaded.progress());
        assertTrue(loaded.complete());
    }

    @Test
    void boardGrowsWithTheVillage() {
        assertEquals(1, Requests.capacity(0));
        assertEquals(1, Requests.capacity(3));
        assertEquals(2, Requests.capacity(4));
        assertEquals(5, Requests.capacity(16));
        assertEquals(5, Requests.capacity(200));
    }

    /** A vila do cidadão vai junto no registro dele, e um registro da 0.3 (sem vila) continua abrindo. */
    @Test
    void citizenRemembersItsVillage() {
        CitizenProfile original = IdentityGenerator.generate(ENTITY, false, "minecraft:farmer", 0);
        UUID village = UUID.randomUUID();
        original.home().setVillage(Optional.of(village));
        original.setOrigin("Vale Verde");
        JsonElement json = CitizenProfile.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        CitizenProfile loaded = CitizenProfile.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(Optional.of(village), loaded.home().village());
        assertEquals("Vale Verde", loaded.origin());

        json.getAsJsonObject().getAsJsonObject("home").remove("village");
        assertTrue(CitizenProfile.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().home().village().isEmpty());
    }
}
