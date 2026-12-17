package net.villagercivilization.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.villagercivilization.VillagerCivilization;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.request.RequestData;
import net.villagercivilization.request.Requests;
import net.villagercivilization.settlement.VillageData;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * O quadro de pedidos de uma vila (seção 13), do servidor para quem clicou no bloco: cada pedido
 * com solicitante, objetivo, progresso, prazo e recompensa, já do ponto de vista de quem olha.
 */
public record RequestBoardPayload(String village, List<Entry> entries) implements CustomPacketPayload {

    /** O pedido está aberto para qualquer um. */
    public static final String OPEN = "open";
    /** Quem está olhando aceitou e ainda não cumpriu. */
    public static final String MINE = "mine";
    /** Quem está olhando aceitou e já pode entregar. */
    public static final String READY = "ready";
    /** Outro jogador aceitou. */
    public static final String TAKEN = "taken";

    /**
     * @param kind      {@code deliver} ou {@code slay}
     * @param target    id do item ou do tipo de entidade
     * @param have      quanto quem olha já tem: itens na mochila, ou abates contados
     * @param status    {@link #OPEN}, {@link #MINE}, {@link #READY} ou {@link #TAKEN}
     * @param hoursLeft horas de jogo até o prazo; negativo, se o pedido não tem prazo
     */
    public record Entry(UUID id, String requester, String profession, String kind, String target, int amount, int have,
                        int emeralds, int friendship, String reason, String status, int hoursLeft) {
    }

    public static final Type<RequestBoardPayload> TYPE = new Type<>(VillagerCivilization.id("request_board"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestBoardPayload> CODEC =
            StreamCodec.ofMember(RequestBoardPayload::write, RequestBoardPayload::read);

    public static RequestBoardPayload of(VillageData village, CitizenRegistry registry, ServerPlayer viewer, long now) {
        List<Entry> entries = new ArrayList<>();
        for (RequestData request : Requests.active(registry, village)) {
            CitizenProfile requester = registry.find(request.requester()).orElse(null);
            if (requester == null) {
                continue;
            }
            boolean mine = request.acceptedBy().filter(viewer.getUUID()::equals).isPresent();
            int have = request.kind() == RequestData.Kind.DELIVER || mine ? Requests.have(registry, viewer, request) : 0;
            String status = request.state() == RequestData.State.OPEN ? OPEN
                    : !mine ? TAKEN : have >= request.amount() ? READY : MINE;
            // Para a estrada, o alvo que vai para a tela é o nome da outra vila.
            String target = request.kind() == RequestData.Kind.ROAD
                    ? Requests.otherVillage(registry, request).map(VillageData::name).orElse("?") : request.target();
            entries.add(new Entry(request.id(), requester.fullName(), requester.profession(), request.kind().id(), target,
                    request.amount(), have, request.emeralds(), request.friendship(), request.reason(), status,
                    request.timeless() ? -1 : (int) Math.max(0, (request.deadline() - now) / 1000)));
        }
        return new RequestBoardPayload(village.name(), entries);
    }

    /** O mesmo quadro em texto, para quem não tem o mod no cliente e para o comando. */
    public Component asText() {
        MutableComponent text = Component.translatable("villagercivilization.request.title", village);
        if (entries.isEmpty()) {
            text.append("\n").append(Component.translatable("villagercivilization.request.none"));
        }
        for (Entry entry : entries) {
            text.append("\n- " + entry.requester() + ": " + entry.kind() + " " + entry.amount() + "x " + entry.target()
                    + " (" + entry.have() + "/" + entry.amount() + ", " + entry.status() + ") -> " + entry.emeralds()
                    + " emeralds, +" + entry.friendship() + ", " + entry.hoursLeft() + "h");
        }
        return text;
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeUtf(village);
        buf.writeVarInt(entries.size());
        for (Entry entry : entries) {
            buf.writeUUID(entry.id());
            buf.writeUtf(entry.requester());
            buf.writeUtf(entry.profession());
            buf.writeUtf(entry.kind());
            buf.writeUtf(entry.target());
            buf.writeVarInt(entry.amount());
            buf.writeVarInt(entry.have());
            buf.writeVarInt(entry.emeralds());
            buf.writeVarInt(entry.friendship());
            buf.writeUtf(entry.reason());
            buf.writeUtf(entry.status());
            buf.writeInt(entry.hoursLeft());
        }
    }

    private static RequestBoardPayload read(RegistryFriendlyByteBuf buf) {
        String village = buf.readUtf();
        int size = Math.min(buf.readVarInt(), 16);
        List<Entry> entries = new ArrayList<>(size);
        for (int n = 0; n < size; n++) {
            entries.add(new Entry(buf.readUUID(), buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(), buf.readUtf(), buf.readInt()));
        }
        return new RequestBoardPayload(village, List.copyOf(entries));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
