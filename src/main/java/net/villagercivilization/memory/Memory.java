package net.villagercivilization.memory;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.villagercivilization.citizen.CitizenProfile;

import java.util.Optional;
import java.util.UUID;

/**
 * O que um cidadão sabe de um acontecimento: qual, como soube, por quem e quando.
 *
 * @param event     id do {@link EventRecord}
 * @param toldBy    UUID lógico de quem contou, quando a fonte é {@link MemorySource#HEARSAY}
 * @param learnedAt tick de jogo em que ficou sabendo
 */
public record Memory(UUID event, MemorySource source, Optional<UUID> toldBy, long learnedAt) {

    public static final Codec<Memory> CODEC = RecordCodecBuilder.create(i -> i.group(
            CitizenProfile.UUID_CODEC.fieldOf("event").forGetter(Memory::event),
            MemorySource.CODEC.fieldOf("source").forGetter(Memory::source),
            CitizenProfile.UUID_CODEC.optionalFieldOf("told_by").forGetter(Memory::toldBy),
            Codec.LONG.fieldOf("learned_at").forGetter(Memory::learnedAt)
    ).apply(i, Memory::new));
}
