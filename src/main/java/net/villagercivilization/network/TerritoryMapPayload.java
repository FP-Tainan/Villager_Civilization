package net.villagercivilization.network;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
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
 * @param terrain o chão em volta, como num mapa do jogo; só o que está carregado no servidor
 */
public record TerritoryMapPayload(String village, List<Place> places, List<Route> routes, int playerX, int playerZ, Terrain terrain)
        implements CustomPacketPayload {

    /** O mapa nunca mostra menos que isto de mundo, para uma vila só não ocupar a tela toda. */
    public static final int MIN_SPAN = 128;
    /** O tamanho do miolo do mapa na tela para o qual o terreno é medido, descontadas as margens dos nomes. */
    private static final int NOMINAL_WIDTH = 270;
    private static final int NOMINAL_HEIGHT = 110;
    /** A grade do terreno: cada célula ocupa dois pontos da tela no tamanho nominal. */
    private static final int COLUMNS = 172;
    private static final int ROWS = 96;

    /**
     * O que o mapa enquadra: o meio e o tamanho, em blocos, de tudo o que ele mostra, com os
     * territórios inteiros. O servidor mede o terreno por isto e o cliente desenha por isto.
     */
    public record View(double midX, double midZ, double spanX, double spanZ) {
        public static View of(List<Place> places) {
            int minX = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE;
            int minZ = Integer.MAX_VALUE;
            int maxZ = Integer.MIN_VALUE;
            for (Place place : places) {
                minX = Math.min(minX, place.x() - place.radius());
                maxX = Math.max(maxX, place.x() + place.radius());
                minZ = Math.min(minZ, place.z() - place.radius());
                maxZ = Math.max(maxZ, place.z() + place.radius());
            }
            return new View((minX + maxX) / 2.0, (minZ + maxZ) / 2.0, Math.max(MIN_SPAN, maxX - minX), Math.max(MIN_SPAN, maxZ - minZ));
        }
    }

    /**
     * O chão do mapa, numa grade: cada célula é a cor de mapa do bloco mais alto no meio dela,
     * mais clara ou mais escura conforme sobe ou desce em relação à vizinha do norte, como nos
     * mapas do jogo. Zero é o que o servidor não tem carregado: fica em branco, terra desconhecida.
     *
     * @param cell o lado de uma célula, em blocos
     */
    public record Terrain(int originX, int originZ, float cell, int columns, int rows, byte[] colors) {
        public static final Terrain NONE = new Terrain(0, 0, 1.0f, 0, 0, new byte[0]);

        public int color(int column, int row) {
            return colors[row * columns + column] & 0xFF;
        }

        /** Mede o chão em volta das vilas do mapa. Não carrega nem gera trechos: lê só o que já está na memória. */
        public static Terrain survey(ServerLevel level, List<Place> places) {
            if (places.isEmpty()) {
                return NONE;
            }
            View view = View.of(places);
            float cell = (float) (Math.max(view.spanX() / NOMINAL_WIDTH, view.spanZ() / NOMINAL_HEIGHT) * 2.0);
            int originX = (int) Math.floor(view.midX() - COLUMNS * cell / 2.0);
            int originZ = (int) Math.floor(view.midZ() - ROWS * cell / 2.0);
            byte[] colors = new byte[COLUMNS * ROWS];
            int[] north = new int[COLUMNS];
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int row = 0; row < ROWS; row++) {
                int z = originZ + (int) ((row + 0.5f) * cell);
                for (int column = 0; column < COLUMNS; column++) {
                    int x = originX + (int) ((column + 0.5f) * cell);
                    LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                    if (chunk == null) {
                        north[column] = Integer.MIN_VALUE;
                        continue;
                    }
                    int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                    BlockState state = chunk.getBlockState(pos.set(x, y, z));
                    MapColor color = state.getMapColor(level, pos);
                    // O que não tem cor de mapa (vidro, tocha, grama alta) deixa ver o que está embaixo.
                    for (int tries = 0; color == MapColor.NONE && tries < 8 && y > level.getMinY(); tries++) {
                        y--;
                        state = chunk.getBlockState(pos.set(x, y, z));
                        color = state.getMapColor(level, pos);
                    }
                    if (color != MapColor.NONE) {
                        boolean flat = north[column] == Integer.MIN_VALUE || north[column] == y || !state.getFluidState().isEmpty();
                        MapColor.Brightness shade = flat ? MapColor.Brightness.NORMAL
                                : y > north[column] ? MapColor.Brightness.HIGH : MapColor.Brightness.LOW;
                        colors[row * COLUMNS + column] = color.getPackedId(shade);
                    }
                    north[column] = y;
                }
            }
            return new Terrain(originX, originZ, cell, COLUMNS, ROWS, colors);
        }
    }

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
        return new TerritoryMapPayload(village.name(), places, routes, viewer.blockPosition().getX(), viewer.blockPosition().getZ(),
                Terrain.survey(viewer.level(), places));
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
        buf.writeInt(terrain.originX());
        buf.writeInt(terrain.originZ());
        buf.writeFloat(terrain.cell());
        buf.writeVarInt(terrain.columns());
        buf.writeVarInt(terrain.rows());
        buf.writeByteArray(terrain.colors());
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
        int playerX = buf.readInt();
        int playerZ = buf.readInt();
        int originX = buf.readInt();
        int originZ = buf.readInt();
        float cell = buf.readFloat();
        int columns = buf.readVarInt();
        int rows = buf.readVarInt();
        byte[] colors = buf.readByteArray(COLUMNS * ROWS);
        Terrain terrain = columns > 0 && rows > 0 && cell > 0 && colors.length == columns * rows
                ? new Terrain(originX, originZ, cell, columns, rows, colors) : Terrain.NONE;
        return new TerritoryMapPayload(village, List.copyOf(places), List.copyOf(routes), playerX, playerZ, terrain);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
