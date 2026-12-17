package net.villagercivilization.persistence;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.villagercivilization.VillagerCivilization;
import net.villagercivilization.citizen.CitizenProfile;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * O registro lógico de cidadãos do mundo inteiro: a fonte de verdade (seção 11).
 * Fica salvo junto do Overworld e vale para todas as dimensões, porque um cidadão
 * continua sendo a mesma pessoa se atravessar um portal.
 */
public final class CitizenRegistry extends SavedData {

    /** Versão do formato salvo; sobe quando o formato muda e uma migração passa a ser necessária. */
    public static final int SCHEMA = 1;

    public static final Codec<CitizenRegistry> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("schema", SCHEMA).forGetter(registry -> SCHEMA),
            CitizenProfile.CODEC.listOf().optionalFieldOf("citizens", List.of())
                    .forGetter(registry -> List.copyOf(registry.citizens.values()))
    ).apply(i, CitizenRegistry::new));

    /** O tipo de correção não importa: os dados são deste mod; o 26.4 só não aceita nulo. */
    public static final SavedDataType<CitizenRegistry> TYPE = new SavedDataType<>(
            VillagerCivilization.id("citizens"), CitizenRegistry::new, CODEC, DataFixTypes.SAVED_DATA_RANDOM_SEQUENCES);

    private final Map<UUID, CitizenProfile> citizens = new LinkedHashMap<>();

    public CitizenRegistry() {
    }

    private CitizenRegistry(int schema, List<CitizenProfile> profiles) {
        if (schema > SCHEMA) {
            VillagerCivilization.LOGGER.warn("O registro de cidadãos foi salvo por uma versão mais nova (formato {}, este mod conhece até {}).", schema, SCHEMA);
        }
        for (CitizenProfile profile : profiles) {
            this.citizens.put(profile.id(), profile);
        }
    }

    public static CitizenRegistry get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public Optional<CitizenProfile> find(UUID id) {
        return Optional.ofNullable(citizens.get(id));
    }

    /** Guarda um cidadão novo. Se o id já existe, o registro antigo vale: ninguém é duplicado. */
    public CitizenProfile add(CitizenProfile profile) {
        CitizenProfile existing = citizens.putIfAbsent(profile.id(), profile);
        if (existing != null) {
            return existing;
        }
        setDirty();
        return profile;
    }

    public Collection<CitizenProfile> all() {
        return Collections.unmodifiableCollection(citizens.values());
    }

    public int size() {
        return citizens.size();
    }
}
