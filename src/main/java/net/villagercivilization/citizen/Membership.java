package net.villagercivilization.citizen;

import java.util.concurrent.atomic.AtomicLong;

/**
 * O contador de mudanças de quem é de que vila (seção 11: "indexar cidadãos por vila"). Sobe
 * sempre que um cidadão muda de vila, nasce, morre ou é carregado do disco. Quem guarda uma lista
 * de moradores a refaz quando o contador mudou, em vez de varrer o mundo a cada consulta.
 */
public final class Membership {

    private static final AtomicLong VERSION = new AtomicLong();

    private Membership() {
    }

    public static long version() {
        return VERSION.get();
    }

    public static void changed() {
        VERSION.incrementAndGet();
    }
}
