package net.villagercivilization.village;

import com.mojang.serialization.Codec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.villagercivilization.VillagerCivilization;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * As aldeias que já têm muralha, por dimensão. Uma aldeia pode nascer com mais de um marcador de
 * muralha (o salto-de-encaixe não limita quantidade), e desenhar de novo estraga: o segundo
 * marcador acha o "chão" no alto da muralha pronta e levanta outra em cima. Aqui cada aldeia,
 * pela posição de onde a estrutura começa, é murada uma vez só; vale também depois de reabrir o mundo.
 */
public final class WallLedger extends SavedData {

    public static final Codec<WallLedger> CODEC = Codec.LONG.listOf().xmap(WallLedger::new, ledger -> List.copyOf(ledger.walled));

    public static final SavedDataType<WallLedger> TYPE = new SavedDataType<>(
            VillagerCivilization.id("walls"), WallLedger::new, CODEC, DataFixTypes.SAVED_DATA_RANDOM_SEQUENCES);

    private final Set<Long> walled = new HashSet<>();

    public WallLedger() {
    }

    private WallLedger(List<Long> walled) {
        this.walled.addAll(walled);
    }

    public static WallLedger get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    /** Reserva a muralha da aldeia que começa em {@code start}. Devolve falso se ela já foi murada. */
    public boolean claim(long start) {
        if (!walled.add(start)) {
            return false;
        }
        setDirty();
        return true;
    }

    public boolean walled(long start) {
        return walled.contains(start);
    }
}
