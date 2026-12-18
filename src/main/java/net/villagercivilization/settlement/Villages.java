package net.villagercivilization.settlement;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.citizen.Membership;
import net.villagercivilization.citizen.VitalState;
import net.villagercivilization.housing.HouseData;
import net.villagercivilization.housing.Housing;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.reputation.ReputationLevel;
import net.villagercivilization.social.Conversations;
import net.villagercivilization.village.VillageContent;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Vilas (seção 08): reconhecer as comunidades que o jogo gerou, fundar novas, e dizer de que
 * vila é cada cidadão e cada pedaço de chão.
 *
 * <p>Cada cidadão é de no máximo uma vila. Quem tem casa é da vila onde a casa fica; quem não
 * tem, da vila em cujo território está. Ninguém troca de vila só por passear: só ao mudar de casa.
 */
public final class Villages {

    /** Raio com que toda vila começa. */
    public static final int INITIAL_RADIUS = 48;
    /** O território cresce com as casas, mas não passa disto. */
    public static final int MAX_RADIUS = 128;
    /** Folga, em blocos, entre a casa mais distante e a borda do território. */
    public static final int MARGIN = 24;
    /** Até onde se procura o sino para servir de centro a uma vila reconhecida. */
    public static final int BELL_RANGE = 48;
    /** Até onde, a partir do centro, se procura o sino para pôr o marco ao lado. */
    public static final int MARKER_BELL_RANGE = 8;

    /** De quanto em quanto tempo há uma rodada de vilas, por dimensão: 5 segundos. */
    public static final int INTERVAL = 100;
    /** De quanto em quanto tempo se confere em que vila cada jogador está: 1 segundo. */
    public static final int PLAYER_INTERVAL = 20;
    /** A reputação comunitária é uma média cara de contar; vale por este tempo: 5 segundos. */
    public static final long REPUTATION_TTL = 100;

    /**
     * Se as vilas são reconhecidas e mantidas sozinhas, a cada rodada. Os testes no mundo desligam:
     * lá vários cenários dividem o mesmo mundo, e a vila de um não pode engolir o chão do outro.
     */
    public static volatile boolean automatic = true;

    /** Em que vila cada jogador estava da última vez. Só em memória. */
    private static final Map<UUID, UUID> WHEREABOUTS = new HashMap<>();
    private static final Map<UUID, Map<UUID, CachedReputation>> REPUTATIONS = new HashMap<>();

    private record CachedReputation(int value, long time) {
    }

    /** O resultado de tentar fundar: a vila fundada ou adotada, ou a vila que impediu. */
    public record Founding(@Nullable VillageData village, @Nullable VillageData blocker, boolean adopted) {
        public boolean ok() {
            return village != null;
        }
    }

    private Villages() {
    }

    // ------------------------------------------------------------------ onde

    /** A vila em cujo território {@code pos} está; se há mais de uma, a de centro mais próximo. */
    public static Optional<VillageData> villageAt(CitizenRegistry registry, String dimension, BlockPos pos) {
        return registry.villages().stream()
                .filter(village -> village.contains(dimension, pos))
                .min(Comparator.comparingDouble(village -> village.distanceSqr(pos)));
    }

    public static Optional<VillageData> villageAt(ServerLevel level, BlockPos pos) {
        return villageAt(CitizenRegistry.get(level.getServer()), Housing.dimensionOf(level), pos);
    }

    public static Optional<VillageData> villageOf(CitizenRegistry registry, CitizenProfile profile) {
        return profile.home().village().flatMap(registry::findVillage);
    }

    /** A vila cujo território ficaria encostado ou por cima de um território novo com centro em {@code pos}. */
    private static Optional<VillageData> overlapping(CitizenRegistry registry, String dimension, BlockPos pos) {
        return registry.villages().stream()
                .filter(village -> village.dimension().equals(dimension))
                .filter(village -> {
                    double reach = village.radius() + INITIAL_RADIUS;
                    return village.distanceSqr(pos) < reach * reach;
                })
                .min(Comparator.comparingDouble(village -> village.distanceSqr(pos)));
    }

    // ------------------------------------------------------------------ fundar e reconhecer

    /**
     * Funda uma vila com centro no Marco da Vila em {@code pos} (seção 08, etapas 1 e 2).
     * O lugar precisa estar livre: longe o bastante de toda outra vila. A exceção é o marco posto
     * dentro de uma vila reconhecida que ainda não tem marco: ele passa a ser o marco dela.
     *
     * @param name o nome escolhido pelo jogador; vazio para sortear
     */
    public static Founding found(ServerLevel level, BlockPos pos, @Nullable ServerPlayer founder, String name) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        String dimension = Housing.dimensionOf(level);

        VillageData here = villageAt(registry, dimension, pos).orElse(null);
        if (here != null && !here.marked()) {
            here.setMarker(Optional.of(pos));
            registry.setDirty();
            return new Founding(here, null, true);
        }
        VillageData blocker = here != null ? here : overlapping(registry, dimension, pos).orElse(null);
        if (blocker != null) {
            return new Founding(null, blocker, false);
        }
        String chosen = VillageNames.clean(name);
        if (chosen.isEmpty() || nameTaken(registry, chosen, null)) {
            chosen = VillageNames.generate(pos.asLong() ^ level.getSeed(), names(registry));
        }
        VillageData village = new VillageData(UUID.randomUUID(), chosen, dimension, pos.asLong(), INITIAL_RADIUS, true,
                Optional.ofNullable(founder).map(ServerPlayer::getUUID),
                founder == null ? "" : founder.getScoreboardName(), level.getGameTime());
        registry.addVillage(village);
        return new Founding(village, null, false);
    }

    /**
     * O Marco da Vila em {@code pos} foi quebrado. A vila fundada por um jogador se dissolve; a
     * reconhecida só fica sem marco. Quem era da vila dissolvida fica sem vila.
     */
    public static void markerRemoved(ServerLevel level, BlockPos pos) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        String dimension = Housing.dimensionOf(level);
        for (VillageData village : List.copyOf(registry.villages())) {
            if (village.marked() && village.center() == pos.asLong() && village.dimension().equals(dimension)) {
                if (village.founder().isPresent()) {
                    dissolve(registry, village);
                } else {
                    village.setMarker(Optional.empty());
                    registry.setDirty();
                }
            }
        }
    }

    public static void dissolve(CitizenRegistry registry, VillageData village) {
        for (CitizenProfile profile : registry.all()) {
            if (profile.home().village().filter(village.id()::equals).isPresent()) {
                profile.home().setVillage(Optional.empty());
            }
        }
        REPUTATIONS.remove(village.id());
        MEMBERS.remove(village.id());
        registry.removeVillage(village.id());
        net.villagercivilization.kingdom.Kingdoms.prune(registry);
    }

    /**
     * Reconhece a comunidade em volta de {@code pos}, se o jogo a tem por vila (há camas, sinos ou
     * postos de trabalho por perto). O centro é o sino mais próximo; sem sino, o próprio lugar.
     * Se já há uma vila logo ao lado, é a mesma comunidade: o território dela cresce até aqui.
     */
    public static Optional<VillageData> recognize(ServerLevel level, BlockPos pos) {
        if (!level.isVillage(pos)) {
            return Optional.empty();
        }
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        String dimension = Housing.dimensionOf(level);
        BlockPos center = level.getPoiManager()
                .findClosest(type -> type.is(PoiTypes.MEETING), pos, BELL_RANGE, PoiManager.Occupancy.ANY)
                .orElse(pos);

        VillageData neighbor = overlapping(registry, dimension, center).orElse(null);
        if (neighbor != null) {
            int needed = (int) Math.ceil(Math.sqrt(neighbor.distanceSqr(pos))) + 1;
            if (needed > MAX_RADIUS) {
                return Optional.empty();
            }
            if (needed > neighbor.radius()) {
                neighbor.setRadius(needed);
                registry.setDirty();
            }
            return Optional.of(neighbor);
        }
        VillageData village = new VillageData(UUID.randomUUID(),
                VillageNames.generate(center.asLong() ^ level.getSeed(), names(registry)),
                dimension, center.asLong(), INITIAL_RADIUS, false, Optional.empty(), "", level.getGameTime());
        registry.addVillage(village);
        offerMarker(level, village);
        return Optional.of(village);
    }

    /**
     * Põe o Marco da Vila no centro de uma vila reconhecida que tem sino: é assim que toda vila
     * gerada pelo jogo já vem com o marco dela, e com um Quadro de Pedidos ao lado. O marco vai para o chão livre mais próximo do sino
     * e passa a ser o centro. Acontece uma vez só por vila; quem quebra o marco não ganha outro.
     */
    public static boolean offerMarker(ServerLevel level, VillageData village) {
        if (village.marked() || village.markerOffered() || !village.dimension().equals(Housing.dimensionOf(level))) {
            return false;
        }
        // O sino é o centro da aldeia gerada, mas a vila pode ter sido reconhecida longe dele, onde
        // estava o primeiro aldeão: procura-se no território todo, e o centro muda para lá.
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        BlockPos bell = level.getPoiManager()
                .findClosest(type -> type.is(PoiTypes.MEETING), village.centerPos(), Math.max(village.radius(), BELL_RANGE), PoiManager.Occupancy.ANY)
                .filter(found -> villageAt(registry, village.dimension(), found).map(owner -> owner == village).orElse(true))
                .orElse(null);
        BlockPos spot = bell == null ? null : markerSpot(level, bell);
        if (spot == null) {
            return false;
        }
        level.setBlockAndUpdate(spot, VillageContent.VILLAGE_MARKER.defaultBlockState());
        village.setMarker(Optional.of(spot));
        village.setMarkerOffered(true);
        // E, ao lado, o Quadro de Pedidos da vila.
        BlockPos board = markerSpot(level, bell);
        if (board != null) {
            level.setBlockAndUpdate(board, VillageContent.REQUEST_BOARD.defaultBlockState());
        }
        registry.setDirty();
        return true;
    }

    /** O chão livre mais próximo do sino: nada no lugar nem em cima, e um bloco firme embaixo. */
    private static @Nullable BlockPos markerSpot(ServerLevel level, BlockPos bell) {
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(bell.offset(-4, -4, -4), bell.offset(4, 1, 4))) {
            int reach = Math.max(Math.abs(pos.getX() - bell.getX()), Math.abs(pos.getZ() - bell.getZ()));
            double distance = pos.distSqr(bell);
            if (reach < 2 || distance >= bestDistance || !level.isLoaded(pos)) {
                continue;
            }
            if (level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir()
                    && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
                best = pos.immutable();
                bestDistance = distance;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ nomes

    /** Troca o nome da vila. Devolve se trocou: o nome não pode ser vazio nem de outra vila. */
    public static boolean rename(CitizenRegistry registry, VillageData village, String name) {
        String cleaned = VillageNames.clean(name);
        if (cleaned.isEmpty() || nameTaken(registry, cleaned, village)) {
            return false;
        }
        village.setName(cleaned);
        registry.setDirty();
        return true;
    }

    private static boolean nameTaken(CitizenRegistry registry, String name, @Nullable VillageData except) {
        return registry.villages().stream().anyMatch(village -> village != except && village.name().equalsIgnoreCase(name));
    }

    private static List<String> names(CitizenRegistry registry) {
        return registry.villages().stream().map(VillageData::name).toList();
    }

    // ------------------------------------------------------------------ quem é de onde

    /**
     * Põe o cidadão na vila certa: a da casa dele; sem casa, a vila onde está (se ainda não é de
     * nenhuma). Se não há vila ali e {@code recognize} deixa, a comunidade é reconhecida agora.
     */
    public static Optional<VillageData> assign(ServerLevel level, LivingEntity entity, boolean recognize) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        CitizenProfile profile = Citizens.resolve(level, entity);
        String dimension = Housing.dimensionOf(level);

        VillageData current = villageOf(registry, profile).orElse(null);
        HouseData house = Housing.houseOf(registry, profile).orElse(null);
        VillageData wanted;
        if (house != null) {
            wanted = villageAt(registry, house.dimension(), BlockPos.of(house.anchor())).orElse(null);
            if (wanted == null && recognize && house.dimension().equals(dimension)) {
                wanted = recognize(level, BlockPos.of(house.anchor())).orElse(null);
            }
        } else if (current != null) {
            wanted = current;
        } else {
            wanted = villageAt(registry, dimension, entity.blockPosition()).orElse(null);
            if (wanted == null && recognize) {
                wanted = recognize(level, entity.blockPosition()).orElse(null);
            }
        }
        if (wanted != current) {
            profile.home().setVillage(Optional.ofNullable(wanted).map(VillageData::id));
            if (wanted != null && profile.origin().isEmpty()) {
                // A primeira vila de alguém é a terra dele.
                profile.setOrigin(wanted.name());
            }
            registry.setDirty();
        }
        return Optional.ofNullable(wanted);
    }

    /** Os cidadãos vivos da vila. */
    public static List<CitizenProfile> members(CitizenRegistry registry, VillageData village) {
        long version = Membership.version();
        Members cached = MEMBERS.get(village.id());
        if (cached != null && cached.version() == version && cached.registry() == registry) {
            return cached.list();
        }
        List<CitizenProfile> list = registry.all().stream()
                .filter(profile -> profile.state() == VitalState.ALIVE
                        && profile.home().village().filter(village.id()::equals).isPresent())
                .toList();
        MEMBERS.put(village.id(), new Members(version, registry, list));
        return list;
    }

    /** A lista de moradores de uma vila, válida enquanto ninguém no mundo mudar de vila, nascer ou morrer. */
    private record Members(long version, CitizenRegistry registry, List<CitizenProfile> list) {
    }

    private static final Map<UUID, Members> MEMBERS = new java.util.concurrent.ConcurrentHashMap<>();

    /** As casas dentro do território. */
    public static List<HouseData> houses(CitizenRegistry registry, VillageData village) {
        return registry.houses().stream()
                .filter(house -> village.contains(house.dimension(), BlockPos.of(house.anchor())))
                .toList();
    }

    // ------------------------------------------------------------------ reputação comunitária

    /**
     * A reputação comunitária (seção 04): o que a vila, em média, pensa do jogador. Quem não tem
     * opinião conta como neutro, então um crime visto por poucos pesa pouco numa vila grande, e
     * pesa cada vez mais conforme a notícia se espalha.
     */
    public static int communityReputation(CitizenRegistry registry, VillageData village, UUID player) {
        List<CitizenProfile> members = members(registry, village);
        if (members.isEmpty()) {
            return 0;
        }
        int sum = 0;
        for (CitizenProfile member : members) {
            sum += member.reputationOf(player);
        }
        return Math.round((float) sum / members.size());
    }

    /** A mesma conta, guardada por alguns segundos: é o que os guardas consultam o tempo todo. */
    public static int cachedReputation(CitizenRegistry registry, VillageData village, UUID player, long now) {
        Map<UUID, CachedReputation> byPlayer = REPUTATIONS.computeIfAbsent(village.id(), id -> new HashMap<>());
        CachedReputation cached = byPlayer.get(player);
        if (cached == null || now - cached.time() >= REPUTATION_TTL || now < cached.time()) {
            cached = new CachedReputation(communityReputation(registry, village, player), now);
            byPlayer.put(player, cached);
        }
        return cached.value();
    }

    /**
     * Se a vila quer o jogador fora (a "expulsão" da seção 04): a reputação comunitária dele é
     * hostil ou pior. Os guardas da vila o atacam enquanto ele estiver no território.
     */
    public static boolean isBanished(ServerLevel level, VillageData village, ServerPlayer player) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        int reputation = cachedReputation(registry, village, player.getUUID(), level.getGameTime());
        // Também quer fora o jogador de um reino inimigo (seção 09: hostilidade).
        return ReputationLevel.of(reputation).refusesTrade()
                || net.villagercivilization.kingdom.Kingdoms.hostileTo(registry, village, player.getUUID());
    }

    /** Se este cidadão (um guarda) deve expulsar o jogador: os dois estão na vila dele, e a vila o quer fora. */
    public static boolean shouldExpel(ServerLevel level, LivingEntity citizen, ServerPlayer player) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        VillageData village = Citizens.find(level, citizen).flatMap(profile -> villageOf(registry, profile)).orElse(null);
        return village != null && village.contains(Housing.dimensionOf(level), player.blockPosition())
                && isBanished(level, village, player);
    }

    // ------------------------------------------------------------------ as rodadas

    /** Uma rodada por dimensão: confere a vila de cada cidadão carregado e ajusta os territórios. */
    public static void tick(ServerLevel level) {
        if (!automatic || (level.getGameTime() + 75) % INTERVAL != 0) {
            return;
        }
        for (LivingEntity citizen : Conversations.loaded(level)) {
            if (citizen.isAlive()) {
                assign(level, citizen, true);
            }
        }
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        String dimension = Housing.dimensionOf(level);
        for (VillageData village : List.copyOf(registry.villages())) {
            if (village.dimension().equals(dimension) && level.isLoaded(village.centerPos())) {
                offerMarker(level, village);
                refresh(registry, village);
            }
        }
    }

    /**
     * Ajusta a vila ao que ela é hoje. O território cresce para abrigar as casas dos moradores, sem
     * invadir o vizinho. A vila reconhecida que ficou sem ninguém vivo é abandonada e some; a que
     * tem marco continua no mapa, vazia, até alguém quebrar o marco.
     */
    public static void refresh(CitizenRegistry registry, VillageData village) {
        List<CitizenProfile> members = members(registry, village);
        if (members.isEmpty() && !village.marked()) {
            dissolve(registry, village);
            return;
        }
        double farthest = 0;
        for (CitizenProfile member : members) {
            HouseData house = Housing.houseOf(registry, member).orElse(null);
            if (house != null && house.dimension().equals(village.dimension())) {
                farthest = Math.max(farthest, Math.sqrt(village.distanceSqr(BlockPos.of(house.anchor()))));
            }
        }
        int wanted = Math.clamp((int) Math.ceil(farthest) + MARGIN, INITIAL_RADIUS, MAX_RADIUS);
        for (VillageData other : registry.villages()) {
            if (other != village && other.dimension().equals(village.dimension())) {
                int room = (int) Math.sqrt(village.distanceSqr(other.centerPos())) - other.radius();
                wanted = Math.min(wanted, Math.max(room, village.radius()));
            }
        }
        if (wanted > village.radius()) {
            village.setRadius(wanted);
            registry.setDirty();
        }
    }

    /** Avisa cada jogador quando ele entra numa vila: o nome dela, ou que não é bem-vindo. */
    public static void tickPlayers(MinecraftServer server) {
        if (server.getTickCount() % PLAYER_INTERVAL != 0) {
            return;
        }
        CitizenRegistry registry = CitizenRegistry.get(server);
        if (registry.villages().isEmpty()) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel level = player.level();
            VillageData village = villageAt(registry, Housing.dimensionOf(level), player.blockPosition()).orElse(null);
            UUID now = village == null ? null : village.id();
            UUID before = now == null ? WHEREABOUTS.remove(player.getUUID()) : WHEREABOUTS.put(player.getUUID(), now);
            if (village != null && village.visit(player.getUUID())) {
                registry.setDirty();
            }
            if (village != null && !village.id().equals(before)) {
                player.sendOverlayMessage(arrival(level, registry, village, player));
            }
        }
    }

    private static Component arrival(ServerLevel level, CitizenRegistry registry, VillageData village, ServerPlayer player) {
        if (isBanished(level, village, player)) {
            return Component.translatable("villagercivilization.village.unwelcome", village.name());
        }
        SettlementTier tier = SettlementTier.of(members(registry, village).size());
        return Component.translatable("villagercivilization.village.arrival", village.name(),
                Component.translatable("villagercivilization.tier." + tier.id()));
    }

    public static void clear() {
        WHEREABOUTS.clear();
        REPUTATIONS.clear();
        MEMBERS.clear();
    }
}
