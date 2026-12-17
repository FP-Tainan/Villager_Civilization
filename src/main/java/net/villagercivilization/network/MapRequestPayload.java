package net.villagercivilization.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.villagercivilization.VillagerCivilization;

/**
 * O jogador pediu o mapa territorial (o botão do painel da vila). O cliente não diz de que vila:
 * o servidor manda o mapa da vila em que o jogador está.
 */
public record MapRequestPayload() implements CustomPacketPayload {

    public static final Type<MapRequestPayload> TYPE = new Type<>(VillagerCivilization.id("map_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MapRequestPayload> CODEC = StreamCodec.unit(new MapRequestPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
