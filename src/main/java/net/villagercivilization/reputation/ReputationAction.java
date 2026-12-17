package net.villagercivilization.reputation;

/**
 * Ações que mexem na opinião de um cidadão e a variação inicial de cada uma
 * (tabela da seção 04; valores sujeitos a balanceamento).
 * Quem só presenciou sente menos do que quem sofreu: ver {@link #witnessDelta()}.
 */
public enum ReputationAction {
    DELIVER_FOOD(5),
    COMPLETE_QUEST(15),
    DEFEND_VILLAGE(25),
    STEAL_CROP(-10),
    ATTACK_VILLAGER(-25),
    KILL_GOLEM(-40),
    KIDNAP_VILLAGER(-50),
    /** Não está na tabela do documento: matar um aldeão pesa tanto quanto sequestrar. */
    KILL_VILLAGER(-50);

    private final int delta;

    ReputationAction(int delta) {
        this.delta = delta;
    }

    /** Variação para o cidadão diretamente envolvido (a vítima ou o beneficiado). */
    public int delta() {
        return delta;
    }

    /** Variação para quem presenciou: metade, arredondada para longe do zero. */
    public int witnessDelta() {
        return delta >= 0 ? (delta + 1) / 2 : (delta - 1) / 2;
    }
}
