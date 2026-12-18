package net.villagercivilization.citizen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Sorteia a identidade de um cidadão novo. A semente é o UUID da entidade, então o mesmo
 * aldeão recebe sempre a mesma pessoa, mesmo que o registro se perca e precise ser refeito.
 * As listas ficam aqui na 0.1; a seção 12 prevê passá-las para datapacks.
 */
public final class IdentityGenerator {

    private static final List<String> MALE_NAMES = List.of(
            "Edric", "Arthur", "Bento", "Caio", "Davi", "Elias", "Fausto", "Gaspar", "Heitor", "Ivo",
            "Joaquim", "Leandro", "Martim", "Nuno", "Otto", "Pedro", "Raul", "Samuel", "Tomás", "Ulisses",
            "Vicente", "Baltazar", "Cosme", "Duarte", "Estevão", "Fernão", "Gonçalo", "Henrique", "Lourenço", "Rodrigo");

    private static final List<String> FEMALE_NAMES = List.of(
            "Helena", "Alice", "Beatriz", "Cecília", "Dalila", "Elisa", "Flora", "Glória", "Inês", "Joana",
            "Lívia", "Marta", "Nina", "Olívia", "Pilar", "Rosa", "Sofia", "Teresa", "Úrsula", "Vera",
            "Aurora", "Branca", "Clara", "Dulce", "Estela", "Filipa", "Graça", "Isaura", "Leonor", "Matilde");

    private static final List<String> SURNAMES = List.of(
            "Carvalho", "Pereira", "Oliveira", "Ferreira", "Moreira", "Nogueira", "Pinheiro", "Figueira", "Macieira", "Salgueiro",
            "Ribeiro", "Monteiro", "Campos", "Prado", "Lago", "Rocha", "Pedreira", "Serra", "Vale", "Fontes",
            "Ferraz", "Machado", "Moleiro", "Pastor", "Barros", "Telhado", "Castelo", "Torres", "Ponte", "Trigueiro");

    /** Comidas que um aldeão consegue ter de verdade no jogo sem mod nenhum. */
    private static final List<String> FOODS = List.of(
            "minecraft:bread", "minecraft:apple", "minecraft:carrot", "minecraft:baked_potato", "minecraft:beetroot_soup",
            "minecraft:pumpkin_pie", "minecraft:cookie", "minecraft:cooked_cod", "minecraft:cooked_salmon", "minecraft:cooked_chicken",
            "minecraft:cooked_mutton", "minecraft:cooked_beef", "minecraft:melon_slice", "minecraft:sweet_berries", "minecraft:honey_bottle",
            "minecraft:mushroom_stew", "minecraft:cake");

    private static final List<String> ACTIVITIES = List.of(
            "gardening", "fishing", "reading", "walking", "talking", "cooking", "stargazing", "woodworking", "music", "animals");

    private IdentityGenerator() {
    }

    /**
     * @param entityId   UUID da entidade física; também é a semente do sorteio
     * @param baby       se a entidade é uma criança
     * @param profession id de registro da profissão atual
     * @param gameTime   tick de jogo atual, para calcular o nascimento
     */
    public static CitizenProfile generate(UUID entityId, boolean baby, String profession, long gameTime) {
        Random random = new Random(entityId.getMostSignificantBits() ^ entityId.getLeastSignificantBits());

        UUID id = new UUID(random.nextLong(), random.nextLong());
        Gender gender = random.nextBoolean() ? Gender.MALE : Gender.FEMALE;
        String firstName = pick(random, gender == Gender.MALE ? MALE_NAMES : FEMALE_NAMES);
        String surname = pick(random, SURNAMES);

        // Criança: 2 a 11 anos. Adulto: 18 a 59, mais provável perto dos 30.
        int age = baby ? 2 + random.nextInt(10) : 18 + (random.nextInt(42) + random.nextInt(42)) / 2;
        long birthTime = gameTime - age * CitizenProfile.TICKS_PER_YEAR - random.nextLong(CitizenProfile.TICKS_PER_YEAR);

        List<String> foods = new ArrayList<>(FOODS);
        // Com mods de comida instalados, um dos pratos preferidos pode ser de lá.
        List<String> modMeals = net.villagercivilization.economy.Foods.modMeals();
        List<String> favorites = new ArrayList<>();
        int count = 2 + random.nextInt(2);
        for (int n = 0; n < count; n++) {
            favorites.add(foods.remove(random.nextInt(foods.size())));
        }
        if (!modMeals.isEmpty()) {
            favorites.set(count - 1, modMeals.get(random.nextInt(modMeals.size())));
        }

        return new CitizenProfile(id, Optional.of(entityId), firstName, surname, gender, birthTime, "",
                VitalState.ALIVE, profession, Personality.random(random), favorites, pick(random, ACTIVITIES),
                Needs.FULL, Map.of(), Optional.empty(), Optional.empty());
    }

    /**
     * Um recém-nascido: o sobrenome vem da família, a idade é zero e os pais já ficam anotados.
     * O resto é sorteado como o de qualquer cidadão.
     */
    public static CitizenProfile newborn(UUID entityId, String surname, List<UUID> parents, long gameTime) {
        CitizenProfile base = generate(entityId, true, "minecraft:none", gameTime);
        return new CitizenProfile(base.id(), base.entityId(), base.firstName(), surname, base.gender(), gameTime, base.origin(),
                VitalState.ALIVE, base.profession(), base.personality(), base.favoriteFoods(), base.favoriteActivity(),
                Needs.FULL, Map.of(), Optional.empty(),
                Optional.of(new HomeState(Optional.empty(), Optional.empty(), parents, List.of(), Optional.empty())));
    }

    private static String pick(Random random, List<String> list) {
        return list.get(random.nextInt(list.size()));
    }
}
