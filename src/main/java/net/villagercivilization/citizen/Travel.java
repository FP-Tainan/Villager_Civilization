package net.villagercivilization.citizen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Optional;
import java.util.UUID;

/**
 * Uma viagem em andamento (seção 11): o cidadão já é da vila de destino no registro, e a
 * entidade dele vai para lá quando estiver carregada e a hora da chegada tiver passado.
 *
 * @param destination a vila para onde ele vai
 * @param arrival     o tempo de jogo em que ele chega
 * @param from        a vila de onde saiu, se ainda se sabe: é por ela que se acha a estrada
 */
public record Travel(UUID destination, long arrival, Optional<UUID> from) {

    public Travel(UUID destination, long arrival) {
        this(destination, arrival, Optional.empty());
    }

    public static final Codec<Travel> CODEC = RecordCodecBuilder.create(i -> i.group(
            CitizenProfile.UUID_CODEC.fieldOf("destination").forGetter(Travel::destination),
            Codec.LONG.fieldOf("arrival").forGetter(Travel::arrival),
            CitizenProfile.UUID_CODEC.optionalFieldOf("from").forGetter(Travel::from)
    ).apply(i, Travel::new));
}
