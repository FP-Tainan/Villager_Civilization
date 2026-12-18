package net.villagercivilization.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.villagercivilization.VillagerCivilization;

import java.util.ArrayList;
import java.util.List;

/**
 * O que o cidadão disse ao jogador e o que o jogador pode responder, para a tela de conversa.
 *
 * @param entityId   o id de rede da entidade, para o retrato e para a resposta
 * @param reputation a opinião dele sobre quem conversa, já com o efeito da última resposta
 * @param line       a fala
 * @param node       o nó de conversa em que se está; vazio para encerrar a conversa
 * @param options    as respostas que o jogador pode dar
 */
public record DialoguePayload(int entityId, String name, String profession, int reputation, Component line, String node,
                              List<Option> options) implements CustomPacketPayload {

    public static final int MAX_OPTIONS = 8;

    /** Uma resposta: o id que volta ao servidor e o texto que o jogador lê. */
    public record Option(String id, Component text) {
    }

    public static final Type<DialoguePayload> TYPE = new Type<>(VillagerCivilization.id("dialogue"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DialoguePayload> CODEC = StreamCodec.ofMember(
            (payload, buf) -> {
                buf.writeVarInt(payload.entityId);
                buf.writeUtf(payload.name);
                buf.writeUtf(payload.profession);
                buf.writeVarInt(payload.reputation + 100);
                ComponentSerialization.STREAM_CODEC.encode(buf, payload.line);
                buf.writeUtf(payload.node);
                buf.writeVarInt(payload.options.size());
                for (Option option : payload.options) {
                    buf.writeUtf(option.id());
                    ComponentSerialization.STREAM_CODEC.encode(buf, option.text());
                }
            },
            buf -> {
                int entityId = buf.readVarInt();
                String name = buf.readUtf();
                String profession = buf.readUtf();
                int reputation = buf.readVarInt() - 100;
                Component line = ComponentSerialization.STREAM_CODEC.decode(buf);
                String node = buf.readUtf();
                int count = Math.min(buf.readVarInt(), MAX_OPTIONS);
                List<Option> options = new ArrayList<>(count);
                for (int n = 0; n < count; n++) {
                    options.add(new Option(buf.readUtf(), ComponentSerialization.STREAM_CODEC.decode(buf)));
                }
                return new DialoguePayload(entityId, name, profession, reputation, line, node, List.copyOf(options));
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
