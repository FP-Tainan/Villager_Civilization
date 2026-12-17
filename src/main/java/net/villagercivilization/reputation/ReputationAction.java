package net.villagercivilization.reputation;

import com.mojang.serialization.Codec;

import java.util.Locale;

/**
 * Ações que mexem na opinião de um cidadão e a variação inicial de cada uma
 * (tabela da seção 04; valores sujeitos a balanceamento).
 * Quem viveu sente a variação cheia, quem viu sente a metade e quem só ouviu falar, um quarto.
 */
public enum ReputationAction {
    DELIVER_FOOD(5),
    /** Não está na tabela do documento: um presente de comida que não é das preferidas. */
    GIVE_FOOD(2),
    COMPLETE_QUEST(15),
    DEFEND_VILLAGE(25),
    STEAL_CROP(-10),
    ATTACK_VILLAGER(-25),
    KILL_GOLEM(-40),
    KIDNAP_VILLAGER(-50),
    /** Não está na tabela do documento: matar um aldeão pesa tanto quanto sequestrar. */
    KILL_VILLAGER(-50);

    public static final Codec<ReputationAction> CODEC = Codec.STRING.xmap(ReputationAction::byId, ReputationAction::id);

    private final int delta;
    private final String id;

    ReputationAction(int delta) {
        this.delta = delta;
        this.id = name().toLowerCase(Locale.ROOT);
    }

    /** Nome salvo em disco e sufixo da chave de tradução {@code villagercivilization.event.<id>}. */
    public String id() {
        return id;
    }

    public static ReputationAction byId(String id) {
        for (ReputationAction action : values()) {
            if (action.id.equals(id)) {
                return action;
            }
        }
        // Uma ação de versão mais nova que este mod não conhece: fica como a mais leve das ofensas.
        return STEAL_CROP;
    }

    /** Um crime é o que pesa contra o autor; só crimes viram boato. */
    public boolean isCrime() {
        return delta < 0;
    }

    /** Variação para o cidadão diretamente envolvido (a vítima ou o beneficiado). */
    public int delta() {
        return delta;
    }

    /** Variação para quem presenciou: metade, arredondada para longe do zero. */
    public int witnessDelta() {
        return half(delta);
    }

    /** Variação para quem só ouviu falar: um quarto, arredondado para longe do zero. */
    public int hearsayDelta() {
        return half(half(delta));
    }

    private static int half(int value) {
        return value >= 0 ? (value + 1) / 2 : (value - 1) / 2;
    }
}
