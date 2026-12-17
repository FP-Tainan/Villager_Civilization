package net.villagercivilization;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.IdentityGenerator;
import net.villagercivilization.citizen.Needs;
import net.villagercivilization.citizen.Travel;
import net.villagercivilization.kingdom.KingdomData;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.request.RequestData;
import net.villagercivilization.road.VillageLinks;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.trade.Shipment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * O plano de testes da seção 13: "salvar e reabrir mundo sem alterar identidade, relações ou
 * estoque" e "migração de dados". O mundo aqui é o registro inteiro, do jeito que vai para o disco.
 */
class WorldSaveTest {

    private static final String OVERWORLD = "minecraft:overworld";

    private static CitizenRegistry world() {
        CitizenRegistry registry = new CitizenRegistry();
        VillageData vale = new VillageData(UUID.randomUUID(), "Vale Verde", OVERWORLD, 1234L, 48, true, Optional.of(UUID.randomUUID()), "Fundador", 500);
        VillageData lago = new VillageData(UUID.randomUUID(), "Vila do Lago", OVERWORLD, 99999L, 64, false, Optional.empty(), "", 900);
        vale.stock().add("minecraft:paper", 37);
        vale.stock().addEmeralds(11);
        vale.learn(lago.id());
        vale.visit(UUID.randomUUID());
        vale.links().put(new VillageLinks.Link(lago.id(), false, 420, List.of(5L, 6L, 7L)));
        vale.links().setPort(Optional.of(4321L));
        vale.setLastDay(17);
        registry.addVillage(vale);
        registry.addVillage(lago);

        KingdomData eldoria = new KingdomData(UUID.randomUUID(), "Eldoria", vale.id(), Optional.empty(), 700, Map.of(), 17);
        KingdomData valoria = new KingdomData(UUID.randomUUID(), "Valoria", lago.id(), Optional.empty(), 800, Map.of(), 17);
        eldoria.setScore(valoria.id(), -45);
        valoria.setScore(eldoria.id(), -45);
        registry.addKingdom(eldoria);
        registry.addKingdom(valoria);
        vale.setKingdom(Optional.of(eldoria.id()));
        lago.setKingdom(Optional.of(valoria.id()));

        CitizenProfile ana = IdentityGenerator.generate(UUID.randomUUID(), false, "minecraft:farmer", 1000);
        CitizenProfile bento = IdentityGenerator.generate(UUID.randomUUID(), false, "minecraft:librarian", 1000);
        ana.home().setVillage(Optional.of(vale.id()));
        ana.home().setPartner(Optional.of(bento.id()));
        ana.setNeeds(new Needs(41, 52, 63, 74, 85));
        ana.addReputation(UUID.fromString("00000000-0000-0000-0000-000000000007"), 33);
        bento.home().setVillage(Optional.of(lago.id()));
        bento.home().setTravel(Optional.of(new Travel(lago.id(), 5555, Optional.of(vale.id()))));
        registry.add(ana);
        registry.add(bento);
        eldoria.setRuler(Optional.of(ana.id()));

        registry.addRequest(new RequestData(UUID.randomUUID(), vale.id(), ana.id(), RequestData.Kind.ROAD, lago.id().toString(), 1, 0,
                20, 20, "road", RequestData.State.ACCEPTED, Optional.of(UUID.randomUUID()), 1000, RequestData.NO_DEADLINE));
        registry.addShipment(new Shipment(UUID.randomUUID(), lago.id(), vale.id(), "minecraft:bread", 16, 4, 9000));
        return registry;
    }

    private static CitizenRegistry reopen(JsonElement saved) {
        return CitizenRegistry.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();
    }

    @Test
    void savingAndReopeningChangesNothing() {
        CitizenRegistry original = world();
        JsonElement saved = CitizenRegistry.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        CitizenRegistry loaded = reopen(saved);

        // O que se salva de novo é igual, campo a campo, ao que foi salvo.
        assertEquals(saved, CitizenRegistry.CODEC.encodeStart(JsonOps.INSTANCE, loaded).getOrThrow());

        // E os pontos que o plano nomeia: identidade, relações e estoque.
        for (CitizenProfile before : original.all()) {
            CitizenProfile after = loaded.find(before.id()).orElseThrow();
            assertEquals(before.fullName(), after.fullName());
            assertEquals(before.gender(), after.gender());
            assertEquals(before.birthTime(), after.birthTime());
            assertEquals(before.profession(), after.profession());
            assertEquals(before.needs(), after.needs());
            assertEquals(before.home().partner(), after.home().partner());
            assertEquals(before.home().village(), after.home().village());
            assertEquals(before.home().travel(), after.home().travel());
        }
        VillageData before = original.villages().iterator().next();
        VillageData after = loaded.findVillage(before.id()).orElseThrow();
        assertEquals(before.stock().items(), after.stock().items());
        assertEquals(before.stock().emeralds(), after.stock().emeralds());
        assertEquals(before.known(), after.known());
        assertEquals(before.links().all(), after.links().all());
        assertEquals(before.kingdom(), after.kingdom());
        assertEquals(17, after.lastDay());
        KingdomData realm = loaded.findKingdom(before.kingdom().orElseThrow()).orElseThrow();
        assertEquals("Eldoria", realm.name());
        assertEquals(-45, realm.relations().values().iterator().next());
        assertEquals(original.shipments(), loaded.shipments());
        assertTrue(loaded.requests().getFirst().timeless());
        assertEquals(RequestData.State.ACCEPTED, loaded.requests().getFirst().state());
    }

    /** Um mundo salvo antes das estradas, dos reinos e do comércio abre, e o que não existia começa vazio. */
    @Test
    void olderSavesStillOpen() {
        JsonObject saved = CitizenRegistry.CODEC.encodeStart(JsonOps.INSTANCE, world()).getOrThrow().getAsJsonObject();
        saved.addProperty("schema", 5);
        saved.remove("kingdoms");
        saved.remove("shipments");
        saved.getAsJsonArray("requests").remove(0);
        for (JsonElement village : saved.getAsJsonArray("villages")) {
            for (String added : List.of("kingdom", "links", "known", "visitors", "stock", "last_day")) {
                village.getAsJsonObject().remove(added);
            }
        }
        for (JsonElement citizen : saved.getAsJsonArray("citizens")) {
            citizen.getAsJsonObject().getAsJsonObject("home").remove("travel");
        }
        CitizenRegistry loaded = reopen(saved);
        assertEquals(2, loaded.size());
        assertEquals(2, loaded.villages().size());
        assertTrue(loaded.kingdoms().isEmpty());
        assertTrue(loaded.shipments().isEmpty());
        for (VillageData village : loaded.villages()) {
            assertTrue(village.kingdom().isEmpty());
            assertTrue(village.known().isEmpty());
            assertTrue(village.links().all().isEmpty());
            assertTrue(village.stock().food() > 0, "a vila antiga ganha o estoque inicial");
        }
        for (CitizenProfile citizen : loaded.all()) {
            assertTrue(citizen.home().travel().isEmpty());
            assertFalse(citizen.fullName().isBlank());
        }
    }

    @Test
    void configIsCreatedReadAndKeptInBounds(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("villagercivilization.json");
        try {
            Config.load(file);
            assertTrue(Files.exists(file), "o arquivo é criado com os padrões");
            assertEquals(8, Config.get().foundingPopulation);
            assertTrue(Config.get().trade);

            Files.writeString(file, "{\"foundingPopulation\": 9999, \"ambushChance\": -3, \"trade\": false}");
            Config.load(file);
            assertEquals(200, Config.get().foundingPopulation);
            assertEquals(0.0f, Config.get().ambushChance);
            assertFalse(Config.get().trade);
            assertTrue(Config.get().migration, "o que falta no arquivo fica no padrão");
            assertTrue(Files.readString(file).contains("maxCatchUpDays"), "e o arquivo é completado");

            Files.writeString(file, "isto não é json {");
            Config.load(file);
            assertEquals(8, Config.get().foundingPopulation);
            assertEquals("isto não é json {", Files.readString(file), "o arquivo ilegível não é apagado");
        } finally {
            Config.load(folder.resolve("padrao.json"));
        }
    }
}
