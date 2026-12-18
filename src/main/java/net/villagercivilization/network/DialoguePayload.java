package net.villagercivilization.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.villagercivilization.VillagerCivilization;

/**
 * O que o cidadão respondeu ao jogador, para a tela de conversa.
 *
 * @param entityId   o id de rede da entidade, para o retrato e para a próxima pergunta
 * @param reputation a opinião dele sobre quem conversa, já com o efeito desta fala
 * @param line       a fala
 */
public record DialoguePayload(int entityId, String name, String profession, int reputation, Component line)
        implements CustomPacketPayload {

    public static final Type<DialoguePayload> TYPE = new Type<>(VillagerCivilization.id("dialogue"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DialoguePayload> CODEC = StreamCodec.ofMember(
            (payload, buf) -> {
                buf.writeVarInt(payload.entityId);
                buf.writeUtf(payload.name);
                buf.writeUtf(payload.profession);
                buf.writeVarInt(payload.reputation + 100);
                ComponentSerialization.STREAM_CODEC.encode(buf, payload.line);
            },
            buf -> new DialoguePayload(buf.readVarInt(), buf.readUtf(), buf.readUtf(), buf.readVarInt() - 100,
                    ComponentSerialization.STREAM_CODEC.decode(buf)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
