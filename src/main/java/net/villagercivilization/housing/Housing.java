package net.villagercivilization.housing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.social.Conversations;
import net.villagercivilization.village.VillageContent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Residências (seção 05): registrar, medir de novo, e pôr cada cidadão numa casa.
 *
 * <p>Cada cidadão mora em no máximo uma casa e cada casa tem no máximo um morador por cama;
 * toda mudança passa por {@link #moveIn} e {@link #moveOut}, que mexem nos dois lados juntos,
 * para ninguém ficar em duas casas.
 */
public final class Housing {

    /** De quanto em quanto tempo há uma rodada de moradia, por dimensão: 5 segundos. */
    public static final int INTERVAL = 100;
    /** Quantos cidadãos sem casa são atendidos por rodada. */
    public static final int MAX_SETTLED_PER_ROUND = 4;
    /** Uma casa é medida de novo no máximo uma vez neste tempo: 30 segundos. */
    public static final long RESCAN_AGE = 600;

    private Housing() {
    }

    // ------------------------------------------------------------------ registrar e medir

    /**
     * Registra a casa de {@code pos}: a cama em que a escritura foi lavrada, ou o bloco de registro
     * antigo. A casa reconhecida no mesmo lugar passa a ser a registrada, com os mesmos moradores.
     */
    public static HouseData register(ServerLevel level, BlockPos pos, @Nullable ServerPlayer owner) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        HouseData existing = houseAt(level, pos).or(() -> houseWithBed(level, pos)).orElse(null);
        if (existing != null) {
            if (!existing.registered()) {
                existing.claim(Optional.ofNullable(owner).map(ServerPlayer::getUUID));
                registry.setDirty();
            }
            rescan(level, existing);
            return existing;
        }
        HouseScan scan = HouseScanner.scan(level, pos);
        HouseData house = new HouseData(UUID.randomUUID(), registry.nextHouseNumber(), dimensionOf(level), pos.asLong(), true,
                Optional.ofNullable(owner).map(ServerPlayer::getUUID), scan, List.of(), level.getGameTime());
        registry.addHouse(house);
        // Quem já morava ali, numa casa reconhecida pela cama, passa para a casa registrada.
        return merge(registry, house);
    }

    /**
     * Uma cama é de uma casa só. Se duas casas dividem cama (a registrada antes de ficar pronta e
     * a reconhecida depois pela cama, por exemplo), fica uma: a registrada, ou a mais antiga. Os
     * moradores da outra passam para ela. Devolve a que ficou.
     */
    private static HouseData merge(CitizenRegistry registry, HouseData house) {
        for (HouseData other : List.copyOf(registry.houses())) {
            if (other == house || !other.dimension().equals(house.dimension()) || !sharesBed(other, house)) {
                continue;
            }
            boolean wins = house.registered() != other.registered() ? house.registered() : house.number() < other.number();
            HouseData winner = wins ? house : other;
            HouseData loser = wins ? other : house;
            for (UUID resident : loser.residents()) {
                registry.find(resident).ifPresent(profile -> {
                    moveOut(registry, profile);
                    moveIn(registry, profile, winner);
                });
            }
            registry.removeHouse(loser.id());
            if (!wins) {
                return other;
            }
        }
        return house;
    }

    /** Remove a casa cuja âncora é {@code pos}; os moradores ficam desabrigados. */
    public static void unregister(ServerLevel level, BlockPos pos) {
        houseAt(level, pos).ifPresent(house -> remove(level, CitizenRegistry.get(level.getServer()), house));
    }

    /**
     * Se a casa registrada ainda tem em que se apoiar: o bloco de registro antigo, ou uma cama. Se
     * a cama da escritura sumiu e a casa tem outra, a âncora passa para ela.
     */
    private static boolean anchored(ServerLevel level, HouseData house) {
        BlockPos anchor = BlockPos.of(house.anchor());
        net.minecraft.world.level.block.state.BlockState state = level.getBlockState(anchor);
        if (state.is(VillageContent.HOUSE_REGISTER) || state.getBlock() instanceof net.minecraft.world.level.block.BedBlock) {
            return true;
        }
        for (Long packed : house.scan().beds()) {
            BlockPos bed = BlockPos.of(packed);
            if (level.isLoaded(bed) && level.getBlockState(bed).getBlock() instanceof net.minecraft.world.level.block.BedBlock) {
                house.setAnchor(packed);
                return true;
            }
        }
        return false;
    }

    public static Optional<HouseData> houseAt(ServerLevel level, BlockPos anchor) {
        String dimension = dimensionOf(level);
        long packed = anchor.asLong();
        for (HouseData house : CitizenRegistry.get(level.getServer()).houses()) {
            if (house.anchor() == packed && house.dimension().equals(dimension)) {
                return Optional.of(house);
            }
        }
        return Optional.empty();
    }

    /**
     * Mede a casa de novo (seção 05: "alterações na casa disparam revalidação"). A casa
     * reconhecida que deixou de valer some; a registrada continua registrada, para o jogador
     * consertar, mas não abriga ninguém. A que perdeu camas desabriga só quem sobrou.
     */
    public static void rescan(ServerLevel level, HouseData house) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        BlockPos anchor = BlockPos.of(house.anchor());
        if (!level.isLoaded(anchor)) {
            return;
        }
        if (house.registered() && !anchored(level, house)) {
            remove(level, registry, house);
            return;
        }
        house.setScan(HouseScanner.scan(level, BlockPos.of(house.anchor())), level.getGameTime());
        registry.setDirty();
        if (merge(registry, house) != house) {
            return;
        }

        if (!house.valid()) {
            if (house.registered()) {
                for (UUID resident : house.residents()) {
                    registry.find(resident).ifPresent(profile -> moveOut(registry, profile));
                }
            } else {
                remove(level, registry, house);
            }
            return;
        }
        List<UUID> residents = house.residents();
        for (int n = residents.size() - 1; n >= house.capacity(); n--) {
            registry.find(residents.get(n)).ifPresent(profile -> moveOut(registry, profile));
        }
    }

    private static void remove(ServerLevel level, CitizenRegistry registry, HouseData house) {
        for (UUID resident : house.residents()) {
            registry.find(resident).ifPresent(profile -> {
                profile.home().setHouse(Optional.empty());
                // A cama guardada deixa de ser dele junto com a casa.
                if (house.registered() && profile.entityId().map(level::getEntity).orElse(null) instanceof Villager villager) {
                    villager.getBrain().eraseMemory(MemoryModuleType.HOME);
                }
            });
        }
        if (house.registered()) {
            Beds.free(level, house);
        }
        registry.removeHouse(house.id());
    }

    // ------------------------------------------------------------------ morar

    public static Optional<HouseData> houseOf(CitizenRegistry registry, CitizenProfile profile) {
        return profile.home().house().flatMap(registry::findHouse);
    }

    /** Muda o cidadão para a casa, se ela vale e tem cama livre. Sai da casa anterior. */
    public static boolean moveIn(CitizenRegistry registry, CitizenProfile profile, HouseData house) {
        if (house.residents().contains(profile.id())) {
            profile.home().setHouse(Optional.of(house.id()));
            return true;
        }
        if (!house.valid() || house.freeBeds() < 1) {
            return false;
        }
        moveOut(registry, profile);
        house.addResident(profile.id());
        profile.home().setHouse(Optional.of(house.id()));
        registry.setDirty();
        return true;
    }

    public static void moveOut(CitizenRegistry registry, CitizenProfile profile) {
        profile.home().house().flatMap(registry::findHouse).ifPresent(house -> house.removeResident(profile.id()));
        if (profile.home().house().isPresent()) {
            profile.home().setHouse(Optional.empty());
            registry.setDirty();
        }
    }

    /**
     * Procura casa para um cidadão sem casa, nesta ordem: a casa onde fica a cama que ele já usa
     * (a das vilas geradas entra por aqui, sem ninguém registrar nada) e a casa do cônjuge ou dos
     * pais. Na casa com escritura só entra quem recebeu a escritura (ou a família de quem recebeu):
     * ninguém se muda para ela por conta própria. Devolve se ele ficou com casa.
     */
    public static boolean settle(ServerLevel level, LivingEntity entity) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        CitizenProfile profile = Citizens.resolve(level, entity);
        if (houseOf(registry, profile).filter(house -> house.residents().contains(profile.id())).isPresent()) {
            return true;
        }
        profile.home().setHouse(Optional.empty());

        // 1. a cama que o aldeão já tomou para si
        if (entity instanceof Villager villager) {
            GlobalPos bed = villager.getBrain().getMemory(MemoryModuleType.HOME).orElse(null);
            if (bed != null && bed.dimension() == level.dimension() && level.isLoaded(bed.pos())) {
                HouseData house = houseWithBed(level, bed.pos()).orElseGet(() -> recognize(level, bed.pos()));
                if (house != null && house.registered()) {
                    // Cama de casa com escritura, e a escritura não é dele: ele larga a cama.
                    villager.getBrain().eraseMemory(MemoryModuleType.HOME);
                } else if (house != null && moveIn(registry, profile, house)) {
                    return true;
                }
            }
        }
        // 2. a família
        for (UUID relative : relatives(profile, level.getGameTime())) {
            HouseData house = registry.find(relative).flatMap(other -> houseOf(registry, other)).orElse(null);
            if (house != null && moveIn(registry, profile, house)) {
                return true;
            }
        }
        return false;
    }

    /** De quem o cidadão segue a casa: o cônjuge sempre; os pais, enquanto é criança. */
    private static List<UUID> relatives(CitizenProfile profile, long now) {
        List<UUID> relatives = new ArrayList<>();
        profile.home().partner().ifPresent(relatives::add);
        if (!profile.isAdult(now)) {
            relatives.addAll(profile.home().parents());
        }
        return relatives;
    }

    public static Optional<HouseData> houseWithBed(ServerLevel level, BlockPos bed) {
        String dimension = dimensionOf(level);
        long packed = bed.asLong();
        for (HouseData house : CitizenRegistry.get(level.getServer()).houses()) {
            if (house.dimension().equals(dimension) && house.scan().beds().contains(packed)) {
                return Optional.of(house);
            }
        }
        return Optional.empty();
    }

    /** Reconhece a casa em volta de uma cama: a casa de vila que ninguém registrou. Nulo se não é uma casa. */
    private static @Nullable HouseData recognize(ServerLevel level, BlockPos bed) {
        HouseScan scan = HouseScanner.scan(level, bed);
        if (!scan.problems(false).isEmpty()) {
            return null;
        }
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        // A cama pode ser de uma casa que já existe e ainda não a tinha medido: é a mesma casa.
        String dimension = dimensionOf(level);
        for (HouseData known : registry.houses()) {
            if (known.dimension().equals(dimension) && scan.beds().stream().anyMatch(known.scan().beds()::contains)) {
                return known;
            }
        }
        HouseData house = new HouseData(UUID.randomUUID(), registry.nextHouseNumber(), dimension, bed.asLong(), false,
                Optional.empty(), scan, List.of(), level.getGameTime());
        registry.addHouse(house);
        return house;
    }

    // ------------------------------------------------------------------ a rodada

    /** Uma rodada: mede de novo a casa carregada há mais tempo sem medir e atende alguns cidadãos sem casa. */
    public static void tick(ServerLevel level) {
        if ((level.getGameTime() + INTERVAL / 2) % INTERVAL != 0) {
            return;
        }
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        String dimension = dimensionOf(level);
        long now = level.getGameTime();

        registry.houses().stream()
                .filter(house -> house.dimension().equals(dimension) && now - house.scannedAt() >= RESCAN_AGE
                        && level.isLoaded(BlockPos.of(house.anchor())))
                .min(Comparator.comparingLong(HouseData::scannedAt))
                .ifPresent(house -> rescan(level, house));

        // As camas da casa com escritura ficam guardadas: aldeão nenhum as toma por conta própria.
        for (HouseData house : registry.houses()) {
            if (house.registered() && house.dimension().equals(dimension)) {
                Beds.reserve(level, house);
            }
        }

        int settled = 0;
        for (LivingEntity citizen : Conversations.loaded(level)) {
            if (settled >= MAX_SETTLED_PER_ROUND) {
                break;
            }
            if (!citizen.isAlive()) {
                continue;
            }
            CitizenProfile profile = Citizens.resolve(level, citizen);
            if (profile.home().travel().isPresent()) {
                // Em viagem: a casa dele é a de destino, e a cama vem na chegada.
                continue;
            }
            HouseData house = houseOf(registry, profile).orElse(null);
            if (citizen instanceof Villager squatter) {
                evict(level, squatter, profile);
            }
            if (house == null) {
                settle(level, citizen);
                settled++;
            } else if (citizen instanceof Villager villager) {
                keepBed(level, registry, villager, profile, house);
            }
        }
    }

    /**
     * Mantém a cama e a casa de acordo. Na casa registrada manda o registro: o morador recebe uma
     * cama dela. Na casa reconhecida manda o aldeão: se ele trocou de cama para fora dela, deixa a
     * casa e procura outra na próxima rodada.
     */
    private static void keepBed(ServerLevel level, CitizenRegistry registry, Villager villager, CitizenProfile profile, HouseData house) {
        if (house.registered()) {
            Beds.assign(level, villager, house, profile.id());
        } else if (Beds.homeOf(level, villager).filter(bed -> !house.scan().beds().contains(bed.asLong())).isPresent()) {
            moveOut(registry, profile);
        }
    }

    /** Quem tomou uma cama de casa com escritura sem ser morador dela larga a cama. */
    private static void evict(ServerLevel level, Villager villager, CitizenProfile profile) {
        BlockPos bed = Beds.homeOf(level, villager).orElse(null);
        if (bed == null) {
            return;
        }
        HouseData house = houseWithBed(level, bed).orElse(null);
        if (house != null && house.registered() && !house.residents().contains(profile.id())) {
            villager.getBrain().eraseMemory(MemoryModuleType.HOME);
        }
    }

    private static boolean sharesBed(HouseData a, HouseData b) {
        for (Long bed : a.scan().beds()) {
            if (b.scan().beds().contains(bed)) {
                return true;
            }
        }
        return false;
    }

    public static String dimensionOf(ServerLevel level) {
        return level.dimension().identifier().toString();
    }
}
