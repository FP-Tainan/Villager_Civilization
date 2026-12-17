package net.villagercivilization.trade;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.villagercivilization.citizen.CitizenProfile;

import java.util.UUID;

/**
 * Uma carga em viagem entre duas vilas (seção 06: "mercadores carregam ou reservam estoque
 * real"). Os itens já saíram do estoque de quem vendeu e ainda não entraram no de quem comprou.
 *
 * @param from    a vila que vendeu
 * @param to      a vila que comprou
 * @param item    o id do item
 * @param amount  quantos
 * @param cost    o que foi pago, em esmeraldas
 * @param arrival o tempo de jogo em que a carga chega
 */
public record Shipment(UUID id, UUID from, UUID to, String item, int amount, int cost, long arrival) {

    public static final Codec<Shipment> CODEC = RecordCodecBuilder.create(i -> i.group(
            CitizenProfile.UUID_CODEC.fieldOf("id").forGetter(Shipment::id),
            CitizenProfile.UUID_CODEC.fieldOf("from").forGetter(Shipment::from),
            CitizenProfile.UUID_CODEC.fieldOf("to").forGetter(Shipment::to),
            Codec.STRING.fieldOf("item").forGetter(Shipment::item),
            Codec.INT.fieldOf("amount").forGetter(Shipment::amount),
            Codec.INT.optionalFieldOf("cost", 0).forGetter(Shipment::cost),
            Codec.LONG.fieldOf("arrival").forGetter(Shipment::arrival)
    ).apply(i, Shipment::new));
}
