package net.villagercivilization.housing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.ArrayList;
import java.util.List;

/**
 * O resultado de medir uma casa por dentro.
 *
 * @param enclosed se o interior é fechado (a varredura não escapou para fora)
 * @param beds     posições empacotadas das cabeceiras de cama: uma cama, um morador
 * @param doors    portas que dão para o interior
 * @param storage  baús, barris e outros recipientes encostados no interior
 * @param area     blocos de chão livre
 * @param lit      se há luz de bloco (tocha, lanterna) em algum ponto do interior
 */
public record HouseScan(boolean enclosed, List<Long> beds, int doors, int storage, int area, boolean lit) {

    public static final HouseScan EMPTY = new HouseScan(false, List.of(), 0, 0, 0, false);

    /** Chão livre mínimo por cama, e o mínimo absoluto de uma casa. */
    public static final int AREA_PER_BED = 2;
    public static final int MIN_AREA = 4;

    public static final Codec<HouseScan> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.fieldOf("enclosed").forGetter(HouseScan::enclosed),
            Codec.LONG.listOf().optionalFieldOf("beds", List.of()).forGetter(HouseScan::beds),
            Codec.INT.optionalFieldOf("doors", 0).forGetter(HouseScan::doors),
            Codec.INT.optionalFieldOf("storage", 0).forGetter(HouseScan::storage),
            Codec.INT.optionalFieldOf("area", 0).forGetter(HouseScan::area),
            Codec.BOOL.optionalFieldOf("lit", false).forGetter(HouseScan::lit)
    ).apply(i, HouseScan::new));

    public HouseScan {
        beds = List.copyOf(beds);
    }

    /**
     * O que impede a casa de valer, como chaves de {@code villagercivilization.house.problem.<chave>}.
     * Com {@code strict} (casa registrada pelo jogador) valem todas as exigências da seção 05:
     * acesso, camas, cobertura, área interna e iluminação. Sem ele, só as duas sem as quais não há casa.
     */
    public List<String> problems(boolean strict) {
        List<String> problems = new ArrayList<>();
        if (!enclosed) {
            problems.add("not_enclosed");
        }
        if (beds.isEmpty()) {
            problems.add("no_bed");
        }
        if (strict) {
            if (doors == 0) {
                problems.add("no_door");
            }
            if (area < Math.max(MIN_AREA, beds.size() * AREA_PER_BED)) {
                problems.add("too_small");
            }
            if (!lit) {
                problems.add("dark");
            }
        }
        return problems;
    }

    /** Qualidade de 0 a 100: casa fechada com cama vale 40; luz, despensa e espaço somam 20 cada. */
    public int quality() {
        if (!enclosed || beds.isEmpty()) {
            return 0;
        }
        int quality = 40;
        if (lit) quality += 20;
        if (storage > 0) quality += 20;
        if (area >= beds.size() * AREA_PER_BED * 3) quality += 20;
        return quality;
    }
}
