package net.villagercivilization.citizen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Os seis traços do documento de projeto (seção 02), cada um de 0 a 100.
 * 50 é o meio-termo; abaixo de 35 o traço é fraco, acima de 65 é marcante.
 */
public record Personality(int courage, int sociability, int curiosity, int diligence, int ambition, int temperament) {

    public static final int MIN = 0;
    public static final int MAX = 100;
    private static final int LOW = 35;
    private static final int HIGH = 65;

    private static final Codec<Integer> TRAIT = Codec.intRange(MIN, MAX);

    public static final Codec<Personality> CODEC = RecordCodecBuilder.create(i -> i.group(
            TRAIT.fieldOf("courage").forGetter(Personality::courage),
            TRAIT.fieldOf("sociability").forGetter(Personality::sociability),
            TRAIT.fieldOf("curiosity").forGetter(Personality::curiosity),
            TRAIT.fieldOf("diligence").forGetter(Personality::diligence),
            TRAIT.fieldOf("ambition").forGetter(Personality::ambition),
            TRAIT.fieldOf("temperament").forGetter(Personality::temperament)
    ).apply(i, Personality::new));

    public Personality {
        courage = clamp(courage);
        sociability = clamp(sociability);
        curiosity = clamp(curiosity);
        diligence = clamp(diligence);
        ambition = clamp(ambition);
        temperament = clamp(temperament);
    }

    /** Sorteia perto do meio: a média de dois sorteios dá menos gente extrema do que um sorteio só. */
    public static Personality random(RandomGenerator random) {
        return new Personality(roll(random), roll(random), roll(random), roll(random), roll(random), roll(random));
    }

    private static int roll(RandomGenerator random) {
        return (random.nextInt(MAX + 1) + random.nextInt(MAX + 1)) / 2;
    }

    private static int clamp(int value) {
        return Math.max(MIN, Math.min(MAX, value));
    }

    /**
     * Os traços marcantes (fora da faixa 35–65), como chaves de tradução
     * ({@code villagercivilization.trait.<chave>}), do mais forte para o mais fraco.
     * Quem não tem traço marcante devolve a lista vazia.
     */
    public List<String> dominantTraits(int limit) {
        List<Scored> scored = new ArrayList<>();
        score(scored, courage, "cowardly", "brave");
        score(scored, sociability, "shy", "friendly");
        score(scored, curiosity, "cautious", "curious");
        score(scored, diligence, "lazy", "hardworking");
        score(scored, ambition, "humble", "ambitious");
        score(scored, temperament, "short_tempered", "calm");
        scored.sort(Comparator.comparingInt(Scored::distance).reversed());
        return scored.stream().limit(limit).map(Scored::key).toList();
    }

    private static void score(List<Scored> out, int value, String low, String high) {
        if (value < LOW) {
            out.add(new Scored(low, 50 - value));
        } else if (value > HIGH) {
            out.add(new Scored(high, value - 50));
        }
    }

    private record Scored(String key, int distance) {
    }
}
