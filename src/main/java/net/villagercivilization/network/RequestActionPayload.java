package net.villagercivilization.network;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.villagercivilization.VillagerCivilization;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.request.RequestData;
import net.villagercivilization.request.Requests;

import java.util.UUID;

/**
 * O que o jogador fez num pedido do quadro, do cliente para o servidor. O cliente só diz qual
 * pedido e qual botão; quem confere e decide tudo é o servidor.
 */
public record RequestActionPayload(UUID request, String action) implements CustomPacketPayload {

    public static final String ACCEPT = "accept";
    public static final String DELIVER = "deliver";
    public static final String ABANDON = "abandon";

    public static final Type<RequestActionPayload> TYPE = new Type<>(VillagerCivilization.id("request_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestActionPayload> CODEC = StreamCodec.ofMember(
            (payload, buf) -> {
                buf.writeUUID(payload.request());
                buf.writeUtf(payload.action());
            },
            buf -> new RequestActionPayload(buf.readUUID(), buf.readUtf(16)));

    /** Faz o que o jogador pediu, diz a ele no que deu e manda o quadro de novo, já atualizado. */
    public static void handle(RequestActionPayload payload, ServerPlayer player) {
        ServerLevel level = player.level();
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        RequestData request = registry.findRequest(payload.request()).orElse(null);
        if (request == null) {
            return;
        }
        Requests.Result result = switch (payload.action()) {
            case ACCEPT -> Requests.accept(level, player, request);
            case DELIVER -> Requests.deliver(level, player, request);
            case ABANDON -> Requests.abandon(level, player, request);
            default -> null;
        };
        if (result == null) {
            return;
        }
        String key = result == Requests.Result.OK ? "villagercivilization.request.done." + payload.action()
                : "villagercivilization.request.result." + result.id();
        // A estrada é conferida aos poucos: o resultado vem depois, e o pedido pode ter sido pago ali mesmo.
        player.sendOverlayMessage(Component.translatable(key));
        registry.findVillage(request.village()).ifPresent(village -> {
            if (ServerPlayNetworking.canSend(player, RequestBoardPayload.TYPE)) {
                ServerPlayNetworking.send(player, RequestBoardPayload.of(village, registry, player, level.getGameTime()));
            }
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
