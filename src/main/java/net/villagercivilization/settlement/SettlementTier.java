package net.villagercivilization.settlement;

import java.util.Locale;

/**
 * A categoria de uma comunidade (seção 08, "expansão e declínio"): sobe e desce com a população.
 * O id é o sufixo de {@code villagercivilization.tier.<id>}.
 */
public enum SettlementTier {
    OUTPOST(0),
    HAMLET(4),
    VILLAGE(10),
    TOWN(25);

    private final int minPopulation;

    SettlementTier(int minPopulation) {
        this.minPopulation = minPopulation;
    }

    public int minPopulation() {
        return minPopulation;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static SettlementTier of(int population) {
        SettlementTier tier = OUTPOST;
        for (SettlementTier candidate : values()) {
            if (population >= candidate.minPopulation) {
                tier = candidate;
            }
        }
        return tier;
    }
}
