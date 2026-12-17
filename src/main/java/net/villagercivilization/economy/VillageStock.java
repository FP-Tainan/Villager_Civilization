package net.villagercivilization.economy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * O inventário comunitário de uma vila (seção 07): itens contados por id, e o tesouro em
 * esmeraldas. É um registro de quantidades, não um baú no mundo: o que entra e sai daqui é o
 * que a vila produz, come, recebe em pedidos e paga em recompensas.
 */
public final class VillageStock {

    /** "Estoque limitado": a vila não guarda mais que isto de cada item. */
    public static final int LIMIT = 640;
    /** Com o que uma vila começa: um pouco de pão e algumas esmeraldas. */
    public static final int STARTING_EMERALDS = 24;
    public static final int STARTING_BREAD = 12;

    /** O que a vila come. Cada unidade é uma refeição, de uma pessoa, por um dia. */
    public static final Set<String> FOODS = Set.of(
            "minecraft:bread", "minecraft:cooked_cod", "minecraft:cooked_salmon", "minecraft:cooked_beef",
            "minecraft:cooked_porkchop", "minecraft:cooked_mutton", "minecraft:cooked_chicken", "minecraft:cooked_rabbit",
            "minecraft:baked_potato", "minecraft:carrot", "minecraft:potato", "minecraft:beetroot", "minecraft:apple",
            "minecraft:melon_slice", "minecraft:sweet_berries", "minecraft:pumpkin_pie", "minecraft:cookie",
            "minecraft:mushroom_stew", "minecraft:beetroot_soup", "minecraft:rabbit_stew", "minecraft:cake",
            "minecraft:golden_carrot");

    public static final Codec<VillageStock> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, Codec.intRange(0, LIMIT)).optionalFieldOf("items", Map.of()).forGetter(VillageStock::items),
            Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("emeralds", 0).forGetter(VillageStock::emeralds)
    ).apply(i, VillageStock::new));

    private final TreeMap<String, Integer> items = new TreeMap<>();
    private int emeralds;

    public VillageStock(Map<String, Integer> items, int emeralds) {
        items.forEach((id, amount) -> {
            if (amount > 0) {
                this.items.put(id, Math.min(amount, LIMIT));
            }
        });
        this.emeralds = Math.max(0, emeralds);
    }

    /** O estoque de uma vila recém-nascida. */
    public static VillageStock starting() {
        return new VillageStock(Map.of("minecraft:bread", STARTING_BREAD), STARTING_EMERALDS);
    }

    /** Os itens, em ordem de id. Só leitura. */
    public Map<String, Integer> items() {
        return Collections.unmodifiableMap(items);
    }

    public int amount(String item) {
        return items.getOrDefault(item, 0);
    }

    /** Guarda até caber e devolve quanto entrou; o que passa do limite se perde. */
    public int add(String item, int amount) {
        int before = amount(item);
        int after = Math.min(LIMIT, before + Math.max(0, amount));
        if (after > 0) {
            items.put(item, after);
        }
        return after - before;
    }

    /** Tira até {@code amount} e devolve quanto saiu. */
    public int take(String item, int amount) {
        int before = amount(item);
        int taken = Math.min(before, Math.max(0, amount));
        if (taken == before) {
            items.remove(item);
        } else {
            items.put(item, before - taken);
        }
        return taken;
    }

    /** Tira tudo ou nada: {@code true} se havia o bastante de cada item. */
    public boolean takeAll(Map<String, Integer> wanted) {
        for (Map.Entry<String, Integer> entry : wanted.entrySet()) {
            if (amount(entry.getKey()) < entry.getValue()) {
                return false;
            }
        }
        wanted.forEach(this::take);
        return true;
    }

    public int emeralds() {
        return emeralds;
    }

    public void addEmeralds(int amount) {
        this.emeralds += Math.max(0, amount);
    }

    /** Tira até {@code amount} esmeraldas do tesouro e devolve quantas saíram. */
    public int takeEmeralds(int amount) {
        int taken = Math.min(emeralds, Math.max(0, amount));
        this.emeralds -= taken;
        return taken;
    }

    /** Quantas refeições há no estoque. */
    public int food() {
        int total = 0;
        for (Map.Entry<String, Integer> entry : items.entrySet()) {
            if (FOODS.contains(entry.getKey())) {
                total += entry.getValue();
            }
        }
        return total;
    }

    /**
     * Serve uma refeição: de preferência uma das comidas de que a pessoa gosta, senão a que
     * houver em maior quantidade. Devolve o id do que foi comido, ou {@code null} se não há comida.
     */
    public String eat(List<String> favorites) {
        for (String favorite : favorites) {
            if (FOODS.contains(favorite) && take(favorite, 1) == 1) {
                return favorite;
            }
        }
        String best = null;
        for (Map.Entry<String, Integer> entry : items.entrySet()) {
            if (FOODS.contains(entry.getKey()) && (best == null || entry.getValue() > items.get(best))) {
                best = entry.getKey();
            }
        }
        if (best != null) {
            take(best, 1);
        }
        return best;
    }
}
