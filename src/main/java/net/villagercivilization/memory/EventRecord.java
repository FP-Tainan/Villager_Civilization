package net.villagercivilization.memory;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.reputation.ReputationAction;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Um acontecimento que alguém presenciou (seção 04): quem fez, a quem, onde, quando e quem viu.
 * O registro guarda o fato uma vez só; cada cidadão guarda apenas uma {@link Memory} que aponta para ele.
 *
 * @param author    UUID do jogador que agiu
 * @param victim    UUID lógico do cidadão envolvido, se a vítima (ou o beneficiado) é um cidadão
 * @param dimension id da dimensão ({@code minecraft:overworld})
 * @param pos       posição empacotada ({@code BlockPos.asLong})
 * @param time      tick de jogo
 * @param witnesses UUIDs lógicos de quem presenciou, sem contar a vítima
 */
public record EventRecord(UUID id, ReputationAction action, UUID author, Optional<UUID> victim,
                          String dimension, long pos, long time, List<UUID> witnesses) {

    public static final Codec<EventRecord> CODEC = RecordCodecBuilder.create(i -> i.group(
            CitizenProfile.UUID_CODEC.fieldOf("id").forGetter(EventRecord::id),
            ReputationAction.CODEC.fieldOf("action").forGetter(EventRecord::action),
            CitizenProfile.UUID_CODEC.fieldOf("author").forGetter(EventRecord::author),
            CitizenProfile.UUID_CODEC.optionalFieldOf("victim").forGetter(EventRecord::victim),
            Codec.STRING.fieldOf("dimension").forGetter(EventRecord::dimension),
            Codec.LONG.fieldOf("pos").forGetter(EventRecord::pos),
            Codec.LONG.fieldOf("time").forGetter(EventRecord::time),
            CitizenProfile.UUID_CODEC.listOf().optionalFieldOf("witnesses", List.of()).forGetter(EventRecord::witnesses)
    ).apply(i, EventRecord::new));

    public EventRecord {
        witnesses = List.copyOf(witnesses);
    }
}
