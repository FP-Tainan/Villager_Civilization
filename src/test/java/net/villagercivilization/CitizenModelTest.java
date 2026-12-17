package net.villagercivilization;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.IdentityGenerator;
import net.villagercivilization.citizen.Personality;
import net.villagercivilization.citizen.SocialState;
import net.villagercivilization.memory.Memory;
import net.villagercivilization.memory.MemorySource;
import net.villagercivilization.reputation.ReputationAction;
import net.villagercivilization.reputation.ReputationLevel;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Os modelos puros: geração de identidade, faixas de reputação e ida e volta do formato salvo. */
class CitizenModelTest {

    private static final UUID ENTITY = UUID.fromString("3f2a8c1e-5b7d-4e9a-a1c3-9d0e7f6b5a42");
    private static final UUID PLAYER = UUID.fromString("0a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d");

    @Test
    void sameEntityAlwaysGetsTheSamePerson() {
        CitizenProfile first = IdentityGenerator.generate(ENTITY, false, "minecraft:farmer", 1000);
        CitizenProfile second = IdentityGenerator.generate(ENTITY, false, "minecraft:farmer", 1000);
        assertEquals(first.id(), second.id());
        assertEquals(first.fullName(), second.fullName());
        assertEquals(first.personality(), second.personality());
        assertEquals(first.favoriteFoods(), second.favoriteFoods());
    }

    @Test
    void agesMatchTheLifeStage() {
        for (int n = 0; n < 200; n++) {
            UUID entity = new UUID(n * 7919L, n * 104729L);
            int adult = IdentityGenerator.generate(entity, false, "minecraft:none", 0).ageYears(0);
            int child = IdentityGenerator.generate(entity, true, "minecraft:none", 0).ageYears(0);
            assertTrue(adult >= 18 && adult < 60, "adulto com " + adult);
            assertTrue(child >= 2 && child < 12, "criança com " + child);
        }
    }

    @Test
    void reputationLevelsFollowTheDesignDocument() {
        assertEquals(ReputationLevel.ENEMY, ReputationLevel.of(-100));
        assertEquals(ReputationLevel.ENEMY, ReputationLevel.of(-75));
        assertEquals(ReputationLevel.HOSTILE, ReputationLevel.of(-74));
        assertEquals(ReputationLevel.HOSTILE, ReputationLevel.of(-25));
        assertEquals(ReputationLevel.NEUTRAL, ReputationLevel.of(-24));
        assertEquals(ReputationLevel.NEUTRAL, ReputationLevel.of(24));
        assertEquals(ReputationLevel.FRIENDLY, ReputationLevel.of(25));
        assertEquals(ReputationLevel.FRIEND, ReputationLevel.of(50));
        assertEquals(ReputationLevel.CLOSE_FRIEND, ReputationLevel.of(75));
        assertTrue(ReputationLevel.HOSTILE.refusesTrade());
        assertFalse(ReputationLevel.NEUTRAL.refusesTrade());
    }

    @Test
    void reputationStaysInsideTheScale() {
        CitizenProfile profile = IdentityGenerator.generate(ENTITY, false, "minecraft:farmer", 0);
        assertEquals(-25, profile.addReputation(PLAYER, ReputationAction.ATTACK_VILLAGER.delta()));
        assertEquals(ReputationLevel.HOSTILE, profile.levelOf(PLAYER));
        for (int n = 0; n < 10; n++) {
            profile.addReputation(PLAYER, ReputationAction.KIDNAP_VILLAGER.delta());
        }
        assertEquals(-100, profile.reputationOf(PLAYER));
        assertEquals(-13, ReputationAction.ATTACK_VILLAGER.witnessDelta());
        assertEquals(3, ReputationAction.DELIVER_FOOD.witnessDelta());
        assertEquals(-7, ReputationAction.ATTACK_VILLAGER.hearsayDelta());
    }

    @Test
    void savedFormatRoundTrips() {
        CitizenProfile original = IdentityGenerator.generate(ENTITY, false, "minecraft:librarian", 5000);
        original.addReputation(PLAYER, 65);
        UUID event = UUID.randomUUID();
        UUID friend = UUID.randomUUID();
        original.social().remember(new Memory(event, MemorySource.HEARSAY, Optional.of(friend), 1234));
        original.social().addRelation(friend, 12);
        original.social().setLastGift(PLAYER, 777);

        JsonElement json = CitizenProfile.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        CitizenProfile loaded = CitizenProfile.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();

        assertEquals(original.id(), loaded.id());
        assertEquals(original.entityId(), loaded.entityId());
        assertEquals(original.fullName(), loaded.fullName());
        assertEquals(original.gender(), loaded.gender());
        assertEquals(original.birthTime(), loaded.birthTime());
        assertEquals(original.profession(), loaded.profession());
        assertEquals(original.personality(), loaded.personality());
        assertEquals(original.favoriteFoods(), loaded.favoriteFoods());
        assertEquals(original.favoriteActivity(), loaded.favoriteActivity());
        assertEquals(65, loaded.reputationOf(PLAYER));
        assertEquals(original.social().memories(), loaded.social().memories());
        assertTrue(loaded.social().knows(event));
        assertEquals(12, loaded.social().relationOf(friend));
        assertEquals(777, loaded.social().lastGiftFrom(PLAYER));
    }

    @Test
    void onlyMarkedTraitsAreDominant() {
        assertTrue(new Personality(50, 50, 50, 50, 50, 50).dominantTraits(3).isEmpty());
        assertEquals(java.util.List.of("brave", "lazy"), new Personality(95, 50, 50, 20, 50, 50).dominantTraits(3));
    }

    @Test
    void oldestMemoriesAreForgotten() {
        CitizenProfile profile = IdentityGenerator.generate(ENTITY, false, "minecraft:farmer", 0);
        UUID first = UUID.randomUUID();
        assertTrue(profile.social().remember(new Memory(first, MemorySource.WITNESS, Optional.empty(), 0)));
        assertFalse(profile.social().remember(new Memory(first, MemorySource.HEARSAY, Optional.empty(), 1)));
        for (int n = 0; n < SocialState.MAX_MEMORIES; n++) {
            profile.social().remember(new Memory(UUID.randomUUID(), MemorySource.WITNESS, Optional.empty(), n));
        }
        assertEquals(SocialState.MAX_MEMORIES, profile.social().memories().size());
        assertFalse(profile.social().knows(first));
    }

    /** Um registro salvo pela 0.1 não tem vida social; ele tem de abrir assim mesmo. */
    @Test
    void savesFromBeforeSocialLifeStillLoad() {
        CitizenProfile original = IdentityGenerator.generate(ENTITY, false, "minecraft:farmer", 0);
        JsonElement json = CitizenProfile.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        json.getAsJsonObject().remove("social");
        CitizenProfile loaded = CitizenProfile.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(original.fullName(), loaded.fullName());
        assertTrue(loaded.social().memories().isEmpty());
    }
}
