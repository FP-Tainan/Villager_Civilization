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
