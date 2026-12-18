package net.villagercivilization.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.villagercivilization.VillagerCivilization;

/**
 * A resposta que o jogador escolheu na conversa. O servidor confere se o nó oferece mesmo essa
 * resposta a ele agora: o cliente só diz qual foi.
 *
 * @param node     o nó de conversa que estava na tela
 * @param response o id da resposta escolhida
 */
public record DialogueChoicePayload(int entityId, String node, String response) implements CustomPacketPayload {

    public static final Type<DialogueChoicePayload> TYPE = new Type<>(VillagerCivilization.id("dialogue_choice"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DialogueChoicePayload> CODEC = StreamCodec.ofMember(
            (payload, buf) -> {
                buf.writeVarInt(payload.entityId);
                buf.writeUtf(payload.node, 128);
                buf.writeUtf(payload.response, 128);
            },
            buf -> new DialogueChoicePayload(buf.readVarInt(), buf.readUtf(128), buf.readUtf(128)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
