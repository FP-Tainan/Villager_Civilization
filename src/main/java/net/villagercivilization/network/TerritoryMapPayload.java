package net.villagercivilization.network;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.villagercivilization.VillagerCivilization;
import net.villagercivilization.kingdom.KingdomData;
import net.villagercivilization.kingdom.Kingdoms;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * O mapa territorial (seção 13), do servidor para o jogador: a vila em que ele está, as vilas de
 * que ela sabe, os reinos delas e os caminhos entre elas. O mapa é o que a vila conhece, não o
 * mundo todo: uma vila desconhecida não aparece.
 *
 * @param village o nome da vila de quem é o mapa
 * @param places  as vilas; a primeira é a vila do mapa
 * @param routes  os caminhos conferidos entre elas
 */
public record TerritoryMapPayload(String village, List<Place> places, List<Route> routes, int playerX, int playerZ)
        implements CustomPacketPayload {

    public static final int MAX_PLACES = 48;

    /**
     * Uma vila no mapa.
     *
     * @param kingdom o nome do reino; vazio para a independente
     * @param realm   o número do reino neste mapa, para a cor; -1 para a independente
     * @param capital se é a capital do reino
     */
    public record Place(String name, int x, int z, int radius, String kingdom, int realm, boolean capital) {
    }

    /** Um caminho entre duas vilas do mapa, pelos índices delas em {@link #places}. */
    public record Route(int from, int to, boolean sea) {
    }

    public static final Type<TerritoryMapPayload> TYPE = new Type<>(VillagerCivilization.id("territory_map"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerritoryMapPayload> CODEC =
            StreamCodec.ofMember(TerritoryMapPayload::write, TerritoryMapPayload::read);

    public static TerritoryMapPayload of(VillageData village, CitizenRegistry registry, ServerPlayer viewer) {
        List<VillageData> shown = new ArrayList<>();
        shown.add(village);
        for (UUID known : village.known()) {
            VillageData other = registry.findVillage(known).orElse(null);
            if (other != null && other.dimension().equals(village.dimension()) && shown.size() < MAX_PLACES) {
                shown.add(other);
            }
        }
        List<UUID> realms = new ArrayList<>();
        List<Place> places = new ArrayList<>();
        for (VillageData place : shown) {
            KingdomData kingdom = Kingdoms.kingdomOf(registry, place).orElse(null);
            if (kingdom != null && !realms.contains(kingdom.id())) {
                realms.add(kingdom.id());
            }
            places.add(new Place(place.name(), place.centerPos().getX(), place.centerPos().getZ(), place.radius(),
                    kingdom == null ? "" : kingdom.name(), kingdom == null ? -1 : realms.indexOf(kingdom.id()),
                    kingdom != null && kingdom.capital().equals(place.id())));
        }
        List<Route> routes = new ArrayList<>();
        for (int a = 0; a < shown.size(); a++) {
            for (int b = a + 1; b < shown.size(); b++) {
                int from = a;
                int to = b;
                shown.get(a).links().to(shown.get(b).id()).ifPresent(link -> routes.add(new Route(from, to, link.sea())));
            }
        }
        return new TerritoryMapPayload(village.name(), places, routes, viewer.blockPosition().getX(), viewer.blockPosition().getZ());
    }

    /** Manda o mapa da vila onde o jogador está; fora de uma vila, avisa que não há mapa ali. */
    public static void send(ServerPlayer player) {
        ServerLevel level = player.level();
        VillageData village = Villages.villageAt(level, player.blockPosition()).orElse(null);
        if (village == null) {
            player.sendOverlayMessage(Component.translatable("villagercivilization.map.no_village"));
            return;
        }
        TerritoryMapPayload map = of(village, CitizenRegistry.get(level.getServer()), player);
        if (ServerPlayNetworking.canSend(player, TYPE)) {
            ServerPlayNetworking.send(player, map);
        } else {
            player.sendSystemMessage(map.asText());
        }
    }

    /** O mesmo mapa em texto, para quem não tem o mod no cliente e para o comando. */
    public Component asText() {
        StringBuilder text = new StringBuilder(village);
        for (int n = 1; n < places.size(); n++) {
            Place place = places.get(n);
            int index = n;
            String route = routes.stream().filter(found -> found.from() == 0 && found.to() == index)
                    .map(found -> found.sea() ? ", sea" : ", road").findFirst().orElse("");
            text.append("\n- ").append(place.name()).append(place.kingdom().isEmpty() ? "" : " (" + place.kingdom() + ")")
                    .append(": ").append(place.x()).append(", ").append(place.z()).append(route);
        }
        return Component.literal(text.toString());
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeUtf(village);
        buf.writeVarInt(places.size());
        for (Place place : places) {
            buf.writeUtf(place.name());
            buf.writeInt(place.x());
            buf.writeInt(place.z());
            buf.writeVarInt(place.radius());
            buf.writeUtf(place.kingdom());
            buf.writeByte(place.realm());
            buf.writeBoolean(place.capital());
        }
        buf.writeVarInt(routes.size());
        for (Route route : routes) {
            buf.writeVarInt(route.from());
            buf.writeVarInt(route.to());
            buf.writeBoolean(route.sea());
        }
        buf.writeInt(playerX);
        buf.writeInt(playerZ);
    }

    private static TerritoryMapPayload read(RegistryFriendlyByteBuf buf) {
        String village = buf.readUtf();
        int size = Math.min(buf.readVarInt(), MAX_PLACES);
        List<Place> places = new ArrayList<>(size);
        for (int n = 0; n < size; n++) {
            places.add(new Place(buf.readUtf(), buf.readInt(), buf.readInt(), buf.readVarInt(), buf.readUtf(), buf.readByte(), buf.readBoolean()));
        }
        int count = Math.min(buf.readVarInt(), MAX_PLACES * MAX_PLACES);
        List<Route> routes = new ArrayList<>(count);
        for (int n = 0; n < count; n++) {
            routes.add(new Route(buf.readVarInt(), buf.readVarInt(), buf.readBoolean()));
        }
        return new TerritoryMapPayload(village, List.copyOf(places), List.copyOf(routes), buf.readInt(), buf.readInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
