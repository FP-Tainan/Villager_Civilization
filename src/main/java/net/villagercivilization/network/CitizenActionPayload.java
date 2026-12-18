package net.villagercivilization.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.villagercivilization.VillagerCivilization;

/**
 * O jogador quer algo de um cidadão que está na frente dele: ver a ficha (a tecla V), cumprimentar,
 * perguntar as novidades ou pedir um favor. O servidor confere se o cidadão existe e está perto.
 *
 * @param entityId o id de rede da entidade
 * @param action   um dos valores de {@link net.villagercivilization.social.Dialogue}
 */
public record CitizenActionPayload(int entityId, int action) implements CustomPacketPayload {

    public static final Type<CitizenActionPayload> TYPE = new Type<>(VillagerCivilization.id("citizen_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CitizenActionPayload> CODEC = StreamCodec.ofMember(
            (payload, buf) -> {
                buf.writeVarInt(payload.entityId);
                buf.writeByte(payload.action);
            },
            buf -> new CitizenActionPayload(buf.readVarInt(), buf.readByte()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
