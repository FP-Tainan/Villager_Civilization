package net.villagercivilization.economy;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * O que é comida para uma vila. As do jogo são uma lista fixa ({@link VillageStock#FOODS}: o que
 * um aldeão come sem passar mal). As de outros mods (Farms and Crops, Wild Animals, qualquer um)
 * entram sozinhas: todo item de outro mod que o jogo trata como comida vale como comida aqui.
 *
 * <p>Antes de {@link #init} (nos testes de unidade, sem o jogo de pé) só vale a lista fixa.
 */
public final class Foods {

    /** Quanto um item de mod precisa alimentar para entrar entre as comidas preferidas: uma refeição, não um tempero. */
    public static final int MEAL = 3;

    private static volatile boolean ready;
    private static final Map<String, Boolean> KNOWN = new ConcurrentHashMap<>();
    private static volatile List<String> meals;

    private Foods() {
    }

    /** Chamado quando o jogo já tem os registros: a partir daqui os itens de outros mods contam. */
    public static void init() {
        ready = true;
        KNOWN.clear();
        meals = null;
    }

    public static boolean ready() {
        return ready;
    }

    public static boolean is(String id) {
        if (VillageStock.FOODS.contains(id)) {
            return true;
        }
        return ready && KNOWN.computeIfAbsent(id, Foods::modFood);
    }

    private static boolean modFood(String id) {
        Identifier key = Identifier.tryParse(id);
        if (key == null || key.getNamespace().equals("minecraft")) {
            return false;
        }
        return BuiltInRegistries.ITEM.getOptional(key).map(item -> nutrition(item) > 0).orElse(false);
    }

    private static int nutrition(Item item) {
        FoodProperties food = item.components().get(DataComponents.FOOD);
        return food == null ? 0 : food.nutrition();
    }

    /** As refeições de outros mods, em ordem de id: de onde saem comidas preferidas além das do jogo. */
    public static List<String> modMeals() {
        if (!ready) {
            return List.of();
        }
        List<String> found = meals;
        if (found == null) {
            found = new ArrayList<>();
            for (Item item : BuiltInRegistries.ITEM) {
                Identifier key = BuiltInRegistries.ITEM.getKey(item);
                if (!key.getNamespace().equals("minecraft") && nutrition(item) >= MEAL) {
                    found.add(key.toString());
                }
            }
            found.sort(null);
            meals = found = List.copyOf(found);
        }
        return found;
    }
}
