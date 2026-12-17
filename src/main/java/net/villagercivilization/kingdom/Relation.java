package net.villagercivilization.kingdom;

import java.util.Locale;

/**
 * A relação diplomática entre dois reinos (seção 09), tirada de uma nota de -100 a 100.
 * Vilas do mesmo reino se tratam como aliadas; uma vila independente é neutra com todas.
 */
public enum Relation {
    /** Comércio favorecido, cooperação e circulação. */
    ALLIANCE,
    /** Interações comuns, sem benefícios especiais. */
    NEUTRAL,
    /** Sem comércio, e ninguém se muda de um para o outro. */
    RIVALRY,
    /** Além disso, os guardas expulsam os jogadores do reino inimigo. */
    HOSTILITY;

    public static final int MIN = -100;
    public static final int MAX = 100;
    public static final int ALLIANCE_FROM = 50;
    public static final int RIVALRY_FROM = -30;
    public static final int HOSTILITY_FROM = -70;

    public static Relation of(int score) {
        if (score >= ALLIANCE_FROM) {
            return ALLIANCE;
        }
        if (score <= HOSTILITY_FROM) {
            return HOSTILITY;
        }
        return score <= RIVALRY_FROM ? RIVALRY : NEUTRAL;
    }

    /** Se as vilas dos dois lados comerciam e recebem os migrantes uma da outra. */
    public boolean trades() {
        return this == ALLIANCE || this == NEUTRAL;
    }

    /** O sufixo de {@code villagercivilization.relation.<id>}. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
