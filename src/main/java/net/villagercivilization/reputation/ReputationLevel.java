package net.villagercivilization.reputation;

/**
 * Faixas da escala de -100 a +100 (seção 04 do documento de projeto):
 * inimigo até -75; hostil até -25; neutro de -24 a +24; amigável a partir de +25;
 * amigo a partir de +50; amigo íntimo a partir de +75.
 */
public enum ReputationLevel {
    ENEMY("enemy"),
    HOSTILE("hostile"),
    NEUTRAL("neutral"),
    FRIENDLY("friendly"),
    FRIEND("friend"),
    CLOSE_FRIEND("close_friend");

    public static final int MIN = -100;
    public static final int MAX = 100;

    private final String id;

    ReputationLevel(String id) {
        this.id = id;
    }

    /** Sufixo da chave de tradução {@code villagercivilization.reputation.<id>}. */
    public String id() {
        return id;
    }

    public static ReputationLevel of(int value) {
        if (value <= -75) return ENEMY;
        if (value <= -25) return HOSTILE;
        if (value < 25) return NEUTRAL;
        if (value < 50) return FRIENDLY;
        if (value < 75) return FRIEND;
        return CLOSE_FRIEND;
    }

    public static int clamp(int value) {
        return Math.max(MIN, Math.min(MAX, value));
    }

    /** Hostil ou pior: o cidadão se recusa a comerciar. */
    public boolean refusesTrade() {
        return this == ENEMY || this == HOSTILE;
    }
}
