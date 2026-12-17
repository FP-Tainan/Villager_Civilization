package net.villagercivilization.migration;

import net.minecraft.server.level.ServerPlayer;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.settlement.VillageData;

import java.util.Comparator;
import java.util.Optional;

/**
 * O conhecimento do mundo (seção 09): uma vila não sabe das outras até alguém contar. Quem conta
 * é o cartógrafo dela, que acha uma vila nova a cada dia de trabalho; o jogador, que visita uma
 * vila e volta para registrar; e quem chega de mudança.
 *
 * <p>Nesta versão o conhecimento é da vila, não de cada cidadão, e só de outras vilas; florestas,
 * rios e rotas ficam para o mapa territorial.
 */
public final class Exploration {

    /** Até onde um cartógrafo chega num dia de trabalho, em blocos. */
    public static final int RANGE = 2000;

    private Exploration() {
    }

    /** A vila mais próxima que {@code village} ainda não conhece, dentro do alcance do cartógrafo. */
    public static Optional<VillageData> nearestUnknown(CitizenRegistry registry, VillageData village) {
        return registry.villages().stream()
                .filter(other -> other != village && other.dimension().equals(village.dimension()) && !village.knows(other.id()))
                .filter(other -> village.distanceSqr(other.centerPos()) <= (double) RANGE * RANGE)
                .min(Comparator.comparingDouble(other -> village.distanceSqr(other.centerPos())));
    }

    /** O cartógrafo da vila descobre a vila desconhecida mais próxima. As duas passam a se conhecer. */
    public static Optional<VillageData> discover(CitizenRegistry registry, VillageData village) {
        Optional<VillageData> found = nearestUnknown(registry, village);
        found.ifPresent(other -> meet(registry, village, other));
        return found;
    }

    /** A vila mais próxima que o jogador já visitou e que {@code village} ainda não conhece. */
    public static Optional<VillageData> visitedUnknown(CitizenRegistry registry, VillageData village, ServerPlayer player) {
        return registry.villages().stream()
                .filter(other -> other != village && !village.knows(other.id()) && other.visitedBy(player.getUUID()))
                .min(Comparator.comparingDouble(other -> other.dimension().equals(village.dimension())
                        ? village.distanceSqr(other.centerPos()) : Double.MAX_VALUE));
    }

    public static void meet(CitizenRegistry registry, VillageData a, VillageData b) {
        a.learn(b.id());
        b.learn(a.id());
        registry.setDirty();
    }
}
