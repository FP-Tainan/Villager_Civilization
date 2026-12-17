package net.villagercivilization.migration;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.citizen.Travel;
import net.villagercivilization.economy.Economy;
import net.villagercivilization.housing.Beds;
import net.villagercivilization.housing.HouseData;
import net.villagercivilization.housing.Housing;
import net.villagercivilization.housing.Invitations;
import net.villagercivilization.kingdom.Kingdoms;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.road.Bandits;
import net.villagercivilization.road.Roads;
import net.villagercivilization.road.VillageLinks;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;
import net.villagercivilization.social.Conversations;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * A migração entre vilas (seções 05, 07 e 11). Uma família que passa fome há dias procura, entre
 * as vilas que a dela conhece, uma com comida guardada e uma casa com cama para todos, e vai.
 *
 * <p>A mudança acontece primeiro no registro, que é a fonte de verdade: no dia da partida a
 * família já é da vila de destino, com a casa reservada, e está "em viagem" até a hora da chegada.
 * A entidade é reconciliada depois: quando ela está carregada e a hora chegou, vai para a vila
 * nova. Se a vila de origem estava descarregada, isso acontece quando alguém a carregar.
 *
 * <p>O tempo da viagem depende do caminho: pela estrada conferida, o passo normal; por mar, de
 * porto a porto, mais depressa; sem uma coisa nem outra, pelo mato, três vezes mais devagar. Quem
 * vai pela estrada e está carregado anda por ela de verdade, de ponto em ponto; se chega andando
 * antes da hora, chegou. Os outros ficam onde estão até a hora e aparecem na vila nova.
 */
public final class Migration {

    /** Com a alimentação neste nível ou abaixo, a família desiste da vila ("crise prolongada"). */
    public static final int CRISIS = 20;
    /** De quanto em quanto tempo os viajantes carregados são conferidos. */
    public static final int INTERVAL = 40;
    /** O passo de um aldeão na estrada: cinco ticks por bloco. */
    public static final int TICKS_PER_BLOCK = 5;
    /** De barco é mais rápido; pelo mato, sem estrada, bem mais lento. */
    public static final int SEA_TICKS_PER_BLOCK = 2;
    public static final int WILD_TICKS_PER_BLOCK = 15;
    public static final long MIN_TRAVEL = 200;
    public static final long MAX_TRAVEL = 72000;
    /** O viajante carregado segue o ponto da estrada até esta distância dele. */
    public static final int WAYPOINT_RANGE = 32;

    private static final String GUARD = "villagercivilization:village_guard";

    /** Uma partida: quem foi, para onde e quando chega. */
    public record Departure(List<CitizenProfile> family, VillageData destination, long arrival, Roads.Route route, boolean ambushed) {
    }

    private Migration() {
    }

    /**
     * Vê se alguma família da vila quer ir embora hoje, e para onde. No máximo uma por dia, para a
     * vila não se esvaziar de uma vez. Guardas não migram: eles ficam com quem ficar.
     */
    public static Optional<Departure> consider(CitizenRegistry registry, VillageData village, long now) {
        for (CitizenProfile head : Villages.members(registry, village)) {
            if (!head.isAdult(now) || head.profession().equals(GUARD) || head.home().travel().isPresent()
                    || head.needs().hunger() > CRISIS) {
                continue;
            }
            List<CitizenProfile> family = Invitations.family(registry, head, now);
            VillageData destination = destinationFor(registry, village, family.size()).orElse(null);
            if (destination != null) {
                return Optional.of(depart(registry, family, village, destination, now));
            }
        }
        return Optional.empty();
    }

    /**
     * A melhor vila para {@code people} pessoas: conhecida pela de origem, na mesma dimensão, com
     * comida para os que já moram lá e para os que chegam, e com uma casa em que caibam todos.
     * Entre as que servem, a mais próxima.
     */
    public static Optional<VillageData> destinationFor(CitizenRegistry registry, VillageData from, int people) {
        return from.known().stream()
                .map(registry::findVillage).flatMap(Optional::stream)
                .filter(other -> other.dimension().equals(from.dimension()))
                // Ninguém se muda para um reino rival ou inimigo.
                .filter(other -> Kingdoms.between(registry, from, other).trades())
                .filter(other -> other.stock().food() >= Economy.reserve(Villages.members(registry, other).size() + people))
                .filter(other -> houseFor(registry, other, people).isPresent())
                .min(Comparator.comparingDouble(other -> from.distanceSqr(other.centerPos())));
    }

    private static Optional<HouseData> houseFor(CitizenRegistry registry, VillageData village, int people) {
        return Villages.houses(registry, village).stream()
                .filter(house -> house.valid() && house.freeBeds() >= people)
                .min(Comparator.comparingInt(HouseData::freeBeds));
    }

    /** Transfere os registros da família para a vila de destino e a põe em viagem. */
    public static Departure depart(CitizenRegistry registry, List<CitizenProfile> family, VillageData from,
                                   VillageData destination, long now) {
        Roads.Route route = Roads.route(from, destination);
        long time = Math.clamp(travelTime(from, destination), MIN_TRAVEL, MAX_TRAVEL);
        // Na estrada sem patrulha a família pode ser assaltada: chega mais tarde e assustada.
        boolean ambushed = route == Roads.Route.ROAD && Bandits.ambushed(from, destination, now);
        if (ambushed) {
            Bandits.ambush(registry, family, from, destination);
            Kingdoms.adjust(registry, from, destination, Kingdoms.RAID_PENALTY);
            time = Math.min(MAX_TRAVEL, time * 2);
        }
        long arrival = now + time;
        HouseData house = houseFor(registry, destination, family.size()).orElse(null);
        for (CitizenProfile member : family) {
            Housing.moveOut(registry, member);
            if (house != null) {
                Housing.moveIn(registry, member, house);
            }
            member.home().setVillage(Optional.of(destination.id()));
            member.home().setTravel(Optional.of(new Travel(destination.id(), arrival, Optional.of(from.id()))));
        }
        // Quem chega conta de onde veio: as duas vilas passam a se conhecer.
        destination.learn(from.id());
        registry.setDirty();
        return new Departure(family, destination, arrival, route, ambushed);
    }

    /** Quanto leva a viagem entre as duas vilas, pelo melhor caminho que existe. */
    public static long travelTime(VillageData from, VillageData to) {
        VillageLinks.Link link = from.links().to(to.id()).orElse(null);
        long distance = Roads.distance(from, to);
        if (link == null) {
            return distance * WILD_TICKS_PER_BLOCK;
        }
        return link.sea() ? distance * SEA_TICKS_PER_BLOCK : (long) link.length() * TICKS_PER_BLOCK;
    }

    /** Uma rodada por dimensão: reconcilia os viajantes que estão carregados. */
    public static void tick(ServerLevel level) {
        if ((level.getGameTime() + 35) % INTERVAL != 0) {
            return;
        }
        for (LivingEntity citizen : List.copyOf(Conversations.loaded(level))) {
            if (citizen.isAlive()) {
                reconcile(level, citizen);
            }
        }
    }

    /**
     * Acerta a entidade com o registro. Em viagem, o aldeão larga a cama antiga; chegada a hora,
     * vai para a vila nova e recebe a cama da casa reservada. Devolve se ele chegou agora.
     */
    public static boolean reconcile(ServerLevel level, LivingEntity entity) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        CitizenProfile profile = Citizens.find(level, entity).orElse(null);
        Travel travel = profile == null ? null : profile.home().travel().orElse(null);
        if (travel == null) {
            return false;
        }
        if (entity instanceof Villager villager && villager.getBrain().hasMemoryValue(MemoryModuleType.HOME)
                && Housing.houseOf(registry, profile).filter(house -> Beds.sleepsIn(level, villager, house)).isEmpty()) {
            villager.releasePoi(MemoryModuleType.HOME);
        }
        VillageData destination = registry.findVillage(travel.destination()).orElse(null);
        boolean here = destination != null && destination.contains(Housing.dimensionOf(level), entity.blockPosition());
        if (level.getGameTime() < travel.arrival() && !here) {
            if (destination != null) {
                walk(registry, entity, travel, destination);
            }
            return false;
        }
        profile.home().setTravel(Optional.empty());
        registry.setDirty();
        if (destination == null || !destination.dimension().equals(Housing.dimensionOf(level))) {
            // A vila sumiu no caminho: ele fica onde está, e a rodada das vilas decide de onde ele é.
            return false;
        }
        if (here) {
            // Chegou andando: só falta a cama.
            if (entity instanceof Villager villager) {
                Housing.houseOf(registry, profile).ifPresent(house -> Beds.assign(level, villager, house));
            }
            return true;
        }
        // Chega ao lado do centro da vila; a busca da altura carrega o pedaço de mundo, uma vez só.
        BlockPos center = destination.centerPos().offset(1, 0, 1);
        level.getChunk(center.getX() >> 4, center.getZ() >> 4);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center.getX(), center.getZ());
        entity.teleportTo(center.getX() + 0.5, y, center.getZ() + 0.5);
        if (entity instanceof Villager villager) {
            Housing.houseOf(registry, profile).ifPresent(house -> Beds.assign(level, villager, house));
        }
        return true;
    }

    /**
     * Põe o viajante a andar pela estrada: ele vai para o ponto seguinte ao mais próximo dele. Só
     * vale para quem foi por estrada e está perto dela; os outros esperam a hora.
     */
    private static void walk(CitizenRegistry registry, LivingEntity entity, Travel travel, VillageData destination) {
        VillageData from = travel.from().flatMap(registry::findVillage).orElse(null);
        VillageLinks.Link link = from == null ? null : from.links().to(destination.id()).orElse(null);
        if (link == null || link.sea()) {
            return;
        }
        nextWaypoint(link.path(), entity.blockPosition()).ifPresent(target -> {
            if (entity instanceof Villager villager) {
                villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(target, 0.6f, 1));
            } else if (entity instanceof Mob mob) {
                mob.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
            }
        });
    }

    /** O ponto do caminho logo depois do mais próximo de {@code at}; vazio se a estrada está longe. */
    public static Optional<BlockPos> nextWaypoint(List<Long> path, BlockPos at) {
        int nearest = -1;
        double best = (double) WAYPOINT_RANGE * WAYPOINT_RANGE;
        for (int n = 0; n < path.size(); n++) {
            double distance = BlockPos.of(path.get(n)).distSqr(at);
            if (distance <= best) {
                best = distance;
                nearest = n;
            }
        }
        return nearest < 0 ? Optional.empty() : Optional.of(BlockPos.of(path.get(Math.min(nearest + 1, path.size() - 1))));
    }
}
