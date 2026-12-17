package net.villagercivilization.migration;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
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
import net.villagercivilization.persistence.CitizenRegistry;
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
 */
public final class Migration {

    /** Com a alimentação neste nível ou abaixo, a família desiste da vila ("crise prolongada"). */
    public static final int CRISIS = 20;
    /** De quanto em quanto tempo os viajantes carregados são conferidos. */
    public static final int INTERVAL = 100;
    /** O passo de um aldeão: cinco ticks por bloco. */
    public static final int TICKS_PER_BLOCK = 5;
    public static final long MIN_TRAVEL = 200;
    public static final long MAX_TRAVEL = 24000;

    private static final String GUARD = "villagercivilization:village_guard";

    /** Uma partida: quem foi, para onde e quando chega. */
    public record Departure(List<CitizenProfile> family, VillageData destination, long arrival) {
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
        long distance = (long) Math.sqrt(from.distanceSqr(destination.centerPos()));
        long arrival = now + Math.clamp(distance * TICKS_PER_BLOCK, MIN_TRAVEL, MAX_TRAVEL);
        HouseData house = houseFor(registry, destination, family.size()).orElse(null);
        for (CitizenProfile member : family) {
            Housing.moveOut(registry, member);
            if (house != null) {
                Housing.moveIn(registry, member, house);
            }
            member.home().setVillage(Optional.of(destination.id()));
            member.home().setTravel(Optional.of(new Travel(destination.id(), arrival)));
        }
        // Quem chega conta de onde veio: as duas vilas passam a se conhecer.
        destination.learn(from.id());
        registry.setDirty();
        return new Departure(family, destination, arrival);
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
        if (level.getGameTime() < travel.arrival()) {
            return false;
        }
        profile.home().setTravel(Optional.empty());
        registry.setDirty();
        VillageData destination = registry.findVillage(travel.destination()).orElse(null);
        if (destination == null || !destination.dimension().equals(Housing.dimensionOf(level))) {
            // A vila sumiu no caminho: ele fica onde está, e a rodada das vilas decide de onde ele é.
            return false;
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
}
