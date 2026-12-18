package net.villagercivilization.housing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.Villager;

import java.util.Optional;

/**
 * A cama física: faz o aldeão dormir na casa em que o registro diz que ele mora.
 * Usa o mesmo mecanismo do jogo (o ponto de interesse da cama e a memória {@code HOME}), então
 * o resto do comportamento vanilla (ir para casa à noite, dormir) continua igual.
 */
public final class Beds {

    private Beds() {
    }

    /** Se a cama que o aldeão usa hoje fica nesta casa. */
    public static boolean sleepsIn(ServerLevel level, Villager villager, HouseData house) {
        return homeOf(level, villager).filter(bed -> house.scan().beds().contains(bed.asLong())).isPresent();
    }

    /** A cama que o aldeão tomou para si, se fica nesta dimensão. */
    public static Optional<BlockPos> homeOf(ServerLevel level, Villager villager) {
        return villager.getBrain().getMemory(MemoryModuleType.HOME)
                .filter(home -> home.dimension() == level.dimension())
                .map(GlobalPos::pos);
    }

    /**
     * Dá ao aldeão uma cama livre da casa e solta a que ele tinha. Devolve se ele ficou com cama
     * na casa (inclusive se já tinha). Sem cama livre, nada muda.
     */
    public static boolean assign(ServerLevel level, Villager villager, HouseData house) {
        return assign(level, villager, house, net.villagercivilization.citizen.Citizens.resolve(level, villager).id());
    }

    /**
     * Na casa com escritura cada morador tem a sua cama: a de mesmo número que ele na lista de
     * moradores. As camas dela ficam guardadas (ver {@link #reserve}), então não há disputa.
     */
    public static boolean assign(ServerLevel level, Villager villager, HouseData house, java.util.UUID resident) {
        if (!house.registered()) {
            return take(level, villager, house);
        }
        int index = house.residents().indexOf(resident);
        if (index < 0 || index >= house.scan().beds().size()) {
            return false;
        }
        BlockPos bed = BlockPos.of(house.scan().beds().get(index));
        Optional<BlockPos> old = homeOf(level, villager);
        if (old.filter(bed::equals).isPresent()) {
            return true;
        }
        if (!level.isLoaded(bed)) {
            return false;
        }
        // A cama de fora volta a ficar livre; a de dentro continua guardada para o dono dela.
        if (old.isPresent() && !house.scan().beds().contains(old.get().asLong())) {
            villager.releasePoi(MemoryModuleType.HOME);
        }
        level.getPoiManager().take(type -> type.is(PoiTypes.HOME), (type, pos) -> pos.equals(bed), bed, 1);
        villager.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), bed));
        return true;
    }

    /** Guarda as camas da casa com escritura: ocupadas no jogo, nenhum aldeão as toma sozinho. */
    public static void reserve(ServerLevel level, HouseData house) {
        PoiManager pois = level.getPoiManager();
        for (Long packed : house.scan().beds()) {
            BlockPos bed = BlockPos.of(packed);
            if (level.isLoaded(bed)) {
                pois.take(type -> type.is(PoiTypes.HOME), (type, pos) -> pos.equals(bed), bed, 1);
            }
        }
    }

    /** Solta as camas guardadas, quando a casa deixa de ter escritura. */
    public static void free(ServerLevel level, HouseData house) {
        PoiManager pois = level.getPoiManager();
        for (Long packed : house.scan().beds()) {
            BlockPos bed = BlockPos.of(packed);
            if (level.isLoaded(bed) && pois.exists(bed, type -> type.is(PoiTypes.HOME))) {
                try {
                    pois.release(bed);
                } catch (IllegalStateException alreadyFree) {
                    // já estava livre
                }
            }
        }
    }

    private static boolean take(ServerLevel level, Villager villager, HouseData house) {
        if (sleepsIn(level, villager, house)) {
            return true;
        }
        PoiManager pois = level.getPoiManager();
        for (Long packed : house.scan().beds()) {
            BlockPos bed = BlockPos.of(packed);
            if (!level.isLoaded(bed)) {
                continue;
            }
            Optional<BlockPos> taken = pois.take(type -> type.is(PoiTypes.HOME), (type, pos) -> pos.equals(bed), bed, 1);
            if (taken.isPresent()) {
                villager.releasePoi(MemoryModuleType.HOME);
                villager.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), bed));
                return true;
            }
        }
        return false;
    }
}
