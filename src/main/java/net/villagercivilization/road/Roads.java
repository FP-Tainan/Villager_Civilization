package net.villagercivilization.road;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.villagercivilization.VillagerCivilization;
import net.villagercivilization.housing.Housing;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * As estradas entre vilas. Uma estrada é um caminho contínuo de blocos de estrada (a tag
 * {@code villagercivilization:road}: tijolos de pedra, cascalho, pedregulho, caminho de terra, e
 * tábuas ou lajes para as pontes) que sai de perto do centro de uma vila e chega perto do centro
 * da outra. O traçado é de quem constrói: o que vale é ligar as duas pontas.
 *
 * <p>A conferência ({@link Survey}) anda pelo caminho aos poucos, alguns blocos por tick, porque
 * uma estrada longa passa por muito mundo descarregado. Conferida, a ligação fica guardada nas
 * duas vilas; ela não é conferida de novo sozinha.
 *
 * <p>Vilas separadas por mar se ligam pelos portos: um bloco de Porto em cada vila, perto da água.
 */
public final class Roads {

    public static final TagKey<Block> ROAD = TagKey.create(Registries.BLOCK, VillagerCivilization.id("road"));

    /** A estrada tem de começar e terminar a até esta distância do centro de cada vila. */
    public static final int REACH = 12;
    /** Quantos blocos de estrada uma conferência examina por tick, e no total antes de desistir. */
    public static final int NODES_PER_TICK = 64;
    public static final int MAX_NODES = 200_000;
    /** O Porto precisa de água a até esta distância. */
    public static final int PORT_WATER = 4;
    /** De quantos em quantos blocos a estrada conferida guarda um ponto, para o viajante seguir. */
    public static final int WAYPOINT_STEP = 8;

    /** Como se vai de uma vila a outra. */
    public enum Route {
        ROAD, SEA, WILD
    }

    /** Uma conferência em andamento, pedida por um jogador no quadro. */
    private record Job(Survey survey, String dimension, BiConsumer<ServerLevel, Survey> done) {
    }

    private static final List<Job> PENDING = new ArrayList<>();

    private Roads() {
    }

    // ------------------------------------------------------------------ as ligações

    /** Como a família iria de {@code from} a {@code to}: por estrada conferida, por mar, ou pelo mato. */
    public static Route route(VillageData from, VillageData to) {
        return from.links().to(to.id()).map(link -> link.sea() ? Route.SEA : Route.ROAD).orElse(Route.WILD);
    }

    public static boolean linked(VillageData a, VillageData b) {
        return a.links().to(b.id()).isPresent();
    }

    /** Se as duas vilas têm porto: basta isso para a ligação por mar existir. */
    public static boolean bothHavePorts(VillageData a, VillageData b) {
        return a.links().port().isPresent() && b.links().port().isPresent();
    }

    /** Guarda a ligação nas duas vilas; {@code path} são os pontos do caminho de {@code a} até {@code b}. */
    public static void link(CitizenRegistry registry, VillageData a, VillageData b, boolean sea, int length, List<Long> path) {
        List<Long> back = new ArrayList<>(path);
        java.util.Collections.reverse(back);
        a.links().put(new VillageLinks.Link(b.id(), sea, length, List.copyOf(path)));
        b.links().put(new VillageLinks.Link(a.id(), sea, length, List.copyOf(back)));
        registry.setDirty();
    }

    public static int distance(VillageData a, VillageData b) {
        return (int) Math.sqrt(a.distanceSqr(b.centerPos()));
    }

    // ------------------------------------------------------------------ o porto

    /** O resultado de pôr um Porto; o id é o sufixo de {@code villagercivilization.port.<id>}. */
    public enum PortResult {
        OK, NO_VILLAGE, NO_WATER, HAS_PORT;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Registra o Porto posto em {@code pos} como o porto da vila dali, e liga-a às vilas com porto que ela conhece. */
    public static PortResult portPlaced(ServerLevel level, BlockPos pos) {
        VillageData village = Villages.villageAt(level, pos).orElse(null);
        return village == null ? PortResult.NO_VILLAGE : portPlaced(level, village, pos);
    }

    public static PortResult portPlaced(ServerLevel level, VillageData village, BlockPos pos) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        if (village.links().port().filter(other -> other != pos.asLong()).isPresent()) {
            return PortResult.HAS_PORT;
        }
        if (!nearWater(level, pos)) {
            return PortResult.NO_WATER;
        }
        village.links().setPort(Optional.of(pos.asLong()));
        registry.setDirty();
        connectPorts(registry, village);
        return PortResult.OK;
    }

    /** O Porto em {@code pos} foi quebrado: a vila fica sem porto e perde as ligações por mar. */
    public static void portRemoved(ServerLevel level, BlockPos pos) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        String dimension = Housing.dimensionOf(level);
        for (VillageData village : registry.villages()) {
            if (village.dimension().equals(dimension) && village.links().port().filter(port -> port == pos.asLong()).isPresent()) {
                village.links().setPort(Optional.empty());
                for (VillageLinks.Link link : village.links().all()) {
                    if (link.sea()) {
                        village.links().remove(link.to());
                        registry.findVillage(link.to()).ifPresent(other -> other.links().remove(village.id()));
                    }
                }
                registry.setDirty();
            }
        }
    }

    /** Liga por mar a vila às vilas que ela conhece, têm porto e ainda não têm ligação com ela. */
    public static int connectPorts(CitizenRegistry registry, VillageData village) {
        int made = 0;
        for (UUID id : village.known()) {
            VillageData other = registry.findVillage(id).orElse(null);
            if (other != null && other.dimension().equals(village.dimension()) && !linked(village, other) && bothHavePorts(village, other)) {
                link(registry, village, other, true, distance(village, other), List.of());
                made++;
            }
        }
        return made;
    }

    private static boolean nearWater(ServerLevel level, BlockPos pos) {
        for (BlockPos near : BlockPos.betweenClosed(pos.offset(-PORT_WATER, -2, -PORT_WATER), pos.offset(PORT_WATER, 1, PORT_WATER))) {
            if (level.getFluidState(near).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ a conferência

    /**
     * A busca de um caminho de estrada entre dois centros. Parte dos blocos de estrada perto da
     * origem e anda de bloco em bloco, inclusive na diagonal e subindo ou descendo um degrau,
     * sempre preferindo o que aproxima do destino.
     */
    public static final class Survey {

        private final ServerLevel level;
        private final BlockPos from;
        private final BlockPos to;
        private final int reach;
        private final PriorityQueue<long[]> open = new PriorityQueue<>((a, b) -> Long.compare(a[1], b[1]));
        private final Map<Long, Integer> walked = new HashMap<>();
        private final Map<Long, Long> cameFrom = new HashMap<>();
        private BlockPos end;
        private BlockPos closest;
        private double closestDistance = Double.MAX_VALUE;
        private int length = -1;
        private boolean finished;

        public Survey(ServerLevel level, BlockPos from, BlockPos to, int reach) {
            this.level = level;
            this.from = from;
            this.to = to;
            this.reach = reach;
            this.closest = from;
            for (BlockPos seed : BlockPos.betweenClosed(from.offset(-reach, -8, -reach), from.offset(reach, 8, reach))) {
                if (isRoad(seed)) {
                    push(seed.immutable(), 0, null);
                }
            }
        }

        /** Bloco de estrada, e seco: o cascalho no fundo do rio não é estrada, a ponte por cima é. */
        private boolean isRoad(BlockPos pos) {
            return level.getBlockState(pos).is(ROAD) && level.getFluidState(pos.above()).isEmpty();
        }

        private double remaining(BlockPos pos) {
            double dx = pos.getX() - to.getX();
            double dz = pos.getZ() - to.getZ();
            return Math.sqrt(dx * dx + dz * dz);
        }

        private void push(BlockPos pos, int steps, BlockPos parent) {
            Integer before = walked.get(pos.asLong());
            if (before != null && before <= steps) {
                return;
            }
            walked.put(pos.asLong(), steps);
            if (parent != null) {
                cameFrom.put(pos.asLong(), parent.asLong());
            }
            double left = remaining(pos);
            if (left < closestDistance) {
                closestDistance = left;
                closest = pos;
            }
            open.add(new long[]{pos.asLong(), steps + (long) left, steps});
        }

        /** Examina até {@code budget} blocos. Devolve se a conferência acabou. */
        public boolean step(int budget) {
            while (!finished && budget-- > 0) {
                long[] next = open.poll();
                if (next == null || walked.size() > MAX_NODES) {
                    finished = true;
                    break;
                }
                BlockPos pos = BlockPos.of(next[0]);
                int steps = (int) next[2];
                if (walked.getOrDefault(next[0], Integer.MAX_VALUE) < steps) {
                    continue;
                }
                if (remaining(pos) <= reach) {
                    length = steps;
                    end = pos;
                    finished = true;
                    break;
                }
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dz == 0) {
                            continue;
                        }
                        for (int dy = -1; dy <= 1; dy++) {
                            BlockPos neighbor = pos.offset(dx, dy, dz);
                            if (isRoad(neighbor)) {
                                push(neighbor, steps + 1, pos);
                            }
                        }
                    }
                }
            }
            return finished;
        }

        public boolean finished() {
            return finished;
        }

        /** Se a estrada liga as duas pontas. */
        public boolean complete() {
            return length >= 0;
        }

        /** O comprimento do caminho achado, em blocos; -1 se não liga. */
        public int length() {
            return length;
        }

        /** O bloco de estrada mais perto do destino a que a busca chegou: onde a estrada para. */
        public BlockPos closest() {
            return closest;
        }

        /** Os pontos do caminho achado, da origem ao destino, um a cada {@link #WAYPOINT_STEP} blocos, já acima do chão. */
        public List<Long> path() {
            List<Long> all = new ArrayList<>();
            for (Long at = end == null ? null : end.asLong(); at != null; at = cameFrom.get(at)) {
                all.add(at);
            }
            java.util.Collections.reverse(all);
            List<Long> points = new ArrayList<>();
            for (int n = 0; n < all.size(); n++) {
                if (n % WAYPOINT_STEP == 0 || n == all.size() - 1) {
                    points.add(BlockPos.of(all.get(n)).above().asLong());
                }
            }
            return points;
        }

        /** Se não há bloco de estrada nenhum perto da origem. */
        public boolean noStart() {
            return walked.isEmpty();
        }
    }

    /** Põe na fila a conferência da estrada entre duas vilas; {@code done} é chamado quando ela acabar. */
    public static void survey(ServerLevel level, VillageData from, VillageData to, BiConsumer<ServerLevel, Survey> done) {
        PENDING.add(new Job(new Survey(level, from.centerPos(), to.centerPos(), REACH), Housing.dimensionOf(level), done));
    }

    public static void tick(ServerLevel level) {
        runPending(level, NODES_PER_TICK);
    }

    /** Anda as conferências desta dimensão, {@code budget} blocos cada, e encerra as que acabaram. */
    public static void runPending(ServerLevel level, int budget) {
        if (PENDING.isEmpty()) {
            return;
        }
        String dimension = Housing.dimensionOf(level);
        List<Job> finished = new ArrayList<>();
        for (Iterator<Job> jobs = PENDING.iterator(); jobs.hasNext(); ) {
            Job job = jobs.next();
            if (job.dimension().equals(dimension) && job.survey().step(budget)) {
                jobs.remove();
                finished.add(job);
            }
        }
        finished.forEach(job -> job.done().accept(level, job.survey()));
    }

    public static void clear() {
        PENDING.clear();
    }

    /** O que o Porto diz a quem clica nele. */
    public static Component portStatus(ServerLevel level, BlockPos pos, ServerPlayer viewer) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        VillageData village = Villages.villageAt(level, pos).filter(here -> here.links().port().filter(port -> port == pos.asLong()).isPresent()).orElse(null);
        if (village == null) {
            return Component.translatable("villagercivilization.port." + portPlaced(level, pos).id());
        }
        List<String> reached = village.links().all().stream().filter(VillageLinks.Link::sea)
                .map(link -> registry.findVillage(link.to()).map(VillageData::name).orElse(null)).filter(name -> name != null).toList();
        return reached.isEmpty() ? Component.translatable("villagercivilization.port.alone", village.name())
                : Component.translatable("villagercivilization.port.linked", village.name(), String.join(", ", reached));
    }
}
