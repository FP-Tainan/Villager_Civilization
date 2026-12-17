package net.villagercivilization.settlement;

import java.util.Collection;
import java.util.List;
import java.util.Random;

/**
 * Sorteia o nome de uma vila, no jeito dos exemplos do documento de projeto: "Vale Verde",
 * "Pedra Alta", "Vila do Lago". A semente decide o nome, então a mesma vila reconhecida de novo
 * recebe o mesmo nome. As listas ficam aqui; a seção 12 prevê passá-las para datapacks.
 */
public final class VillageNames {

    /** Nome mais comprido que isso não cabe no painel nem no aviso de chegada. */
    public static final int MAX_LENGTH = 32;

    private static final List<String> MASCULINE = List.of(
            "Vale", "Monte", "Porto", "Campo", "Bosque", "Rio", "Outeiro", "Prado", "Moinho", "Castelo", "Recanto", "Pomar");
    private static final List<String> MASCULINE_ADJECTIVES = List.of(
            "Verde", "Alto", "Velho", "Novo", "Dourado", "Sereno", "Frio", "Claro", "Largo", "Antigo", "Belo", "Fundo");

    private static final List<String> FEMININE = List.of(
            "Pedra", "Vila", "Fonte", "Serra", "Ponte", "Lagoa", "Ribeira", "Colina", "Aldeia", "Torre", "Várzea", "Clareira");
    private static final List<String> FEMININE_ADJECTIVES = List.of(
            "Verde", "Alta", "Velha", "Nova", "Dourada", "Serena", "Fria", "Clara", "Larga", "Antiga", "Bela", "Funda");

    private static final List<String> COMPLEMENTS = List.of(
            "do Lago", "do Ferro", "das Flores", "dos Ventos", "do Sol", "da Lua", "do Carvalho", "das Pedras",
            "do Trigo", "dos Pinheiros", "da Neblina", "do Mel");

    private VillageNames() {
    }

    /** Um nome que ainda não está em {@code taken}. Depois de muitas tentativas, numera. */
    public static String generate(long seed, Collection<String> taken) {
        Random random = new Random(seed);
        String name = one(random);
        for (int tries = 0; tries < 32 && taken.contains(name); tries++) {
            name = one(random);
        }
        if (!taken.contains(name)) {
            return name;
        }
        for (int number = 2; ; number++) {
            String numbered = name + " " + number;
            if (!taken.contains(numbered)) {
                return numbered;
            }
        }
    }

    private static String one(Random random) {
        boolean masculine = random.nextBoolean();
        String noun = pick(random, masculine ? MASCULINE : FEMININE);
        if (random.nextInt(3) == 0) {
            return noun + " " + pick(random, COMPLEMENTS);
        }
        return noun + " " + pick(random, masculine ? MASCULINE_ADJECTIVES : FEMININE_ADJECTIVES);
    }

    /** Arruma um nome escolhido pelo jogador; vazio se não sobra nada que sirva. */
    public static String clean(String name) {
        String cleaned = name.strip().replaceAll("\\s+", " ");
        return cleaned.length() > MAX_LENGTH ? cleaned.substring(0, MAX_LENGTH).strip() : cleaned;
    }

    private static String pick(Random random, List<String> list) {
        return list.get(random.nextInt(list.size()));
    }
}
