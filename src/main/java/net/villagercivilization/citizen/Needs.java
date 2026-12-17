package net.villagercivilization.citizen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * Necessidades do cidadão (seção 02), de 0 (crítico) a 100 (pleno).
 * Na 0.1 elas só existem e são salvas; o consumo e a recuperação entram com a economia (0.6).
 */
public record Needs(int hunger, int energy, int safety, int social, int satisfaction) {

    public static final Needs FULL = new Needs(100, 100, 100, 100, 100);

    private static final Codec<Integer> LEVEL = Codec.intRange(0, 100);

    public static final Codec<Needs> CODEC = RecordCodecBuilder.create(i -> i.group(
            LEVEL.fieldOf("hunger").forGetter(Needs::hunger),
            LEVEL.fieldOf("energy").forGetter(Needs::energy),
            LEVEL.fieldOf("safety").forGetter(Needs::safety),
            LEVEL.fieldOf("social").forGetter(Needs::social),
            LEVEL.fieldOf("satisfaction").forGetter(Needs::satisfaction)
    ).apply(i, Needs::new));

    public Needs {
        hunger = clamp(hunger);
        energy = clamp(energy);
        safety = clamp(safety);
        social = clamp(social);
        satisfaction = clamp(satisfaction);
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(100, value));
    }
}
