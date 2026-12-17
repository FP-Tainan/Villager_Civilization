package net.villagercivilization.economy;

import net.minecraft.server.level.ServerLevel;
import net.villagercivilization.Config;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Needs;
import net.villagercivilization.housing.Housing;
import net.villagercivilization.kingdom.Kingdoms;
import net.villagercivilization.migration.Exploration;
import net.villagercivilization.migration.Migration;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.trade.Trade;
import net.villagercivilization.settlement.Villages;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A economia da vila (seções 06 e 07), um dia de jogo de cada vez. Em cada dia, quem tem ofício
 * produz o que o ofício dá, gastando o que ele pede do estoque; depois todos comem do estoque, e
 * as necessidades de cada um andam conforme o dia que tiveram.
 *
 * <p>É uma conta sobre o registro, sem mexer em blocos: o fazendeiro não precisa de uma horta de
 * verdade para o pão aparecer. Por isso ela roda igual com a vila carregada ou não (seção 11:
 * simulação virtual). O trabalho físico no mundo fica para depois.
 */
public final class Economy {

    /** Um dia de jogo, em ticks. */
    public static final long DAY = 24000;
    /** De quanto em quanto tempo se confere se o dia virou: um minuto. */
    public static final int INTERVAL = 1200;
    /** De quanto em quanto tempo se vê se o dia virou, e quantas vilas rodam o dia delas de cada vez (seção 11: "limite por tick"). */
    public static final int ROUND = 20;
    public static final int VILLAGES_PER_ROUND = 4;
    /** Quantos dias de comida a vila quer ter guardados ("reservas mínimas"). */
    public static final int RESERVE_DAYS = 2;
    /** Abaixo disto de alimentação, a pessoa trabalha pela metade ("fome reduz produtividade"). */
    public static final int HUNGRY = 30;
    /** Quantos dias atrasados uma vila recupera de uma vez ("limite de recuperação para evitar picos"), se a configuração não disser outro. */
    public static final int MAX_CATCH_UP = 3;

    private static final int FED = 25;
    private static final int UNFED = -20;
    private static final String GUARD = "villagercivilization:village_guard";
    private static final String CARTOGRAPHER = "minecraft:cartographer";

    /**
     * O trabalho de um dia de uma profissão.
     *
     * @param inputs   o que sai do estoque; sem tudo isso, não há produção
     * @param outputs  o que entra no estoque
     * @param emeralds o que o trabalho rende ao tesouro (o que a vila vende para fora)
     */
    public record Work(Map<String, Integer> inputs, Map<String, Integer> outputs, int emeralds) {
    }

    /** O que cada ofício faz num dia. Fica aqui na 0.6; a seção 12 prevê datapacks. */
    private static final Map<String, Work> WORK = Map.ofEntries(
            Map.entry("minecraft:farmer", work(Map.of(), Map.of("bread", 4), 0)),
            Map.entry("minecraft:fisherman", work(Map.of(), Map.of("cooked_cod", 3), 0)),
            Map.entry("minecraft:butcher", work(Map.of(), Map.of("cooked_beef", 3), 0)),
            Map.entry("minecraft:shepherd", work(Map.of(), Map.of("white_wool", 2), 1)),
            Map.entry("minecraft:librarian", work(Map.of("paper", 3), Map.of("book", 1), 1)),
            Map.entry("minecraft:cartographer", work(Map.of("paper", 2), Map.of("map", 1), 1)),
            Map.entry("minecraft:toolsmith", work(Map.of("iron_ingot", 2, "coal", 1), Map.of(), 3)),
            Map.entry("minecraft:weaponsmith", work(Map.of("iron_ingot", 2, "coal", 1), Map.of(), 3)),
            Map.entry("minecraft:armorer", work(Map.of("iron_ingot", 2, "coal", 1), Map.of(), 3)),
            Map.entry("minecraft:cleric", work(Map.of("redstone", 2), Map.of(), 2)),
            Map.entry("minecraft:fletcher", work(Map.of("stick", 4, "feather", 2), Map.of("arrow", 8), 1)),
            Map.entry("minecraft:leatherworker", work(Map.of("leather", 2), Map.of(), 2)),
            Map.entry("minecraft:mason", work(Map.of("clay_ball", 4), Map.of("brick", 4), 1)));

    /** O que aconteceu num dia, para os testes e o comando. */
    public record DayReport(int workers, int idle, int fed, int unfed, int emeraldsEarned, Optional<VillageData> discovered) {
    }

    private Economy() {
    }

    private static Work work(Map<String, Integer> inputs, Map<String, Integer> outputs, int emeralds) {
        return new Work(prefixed(inputs), prefixed(outputs), emeralds);
    }

    private static Map<String, Integer> prefixed(Map<String, Integer> items) {
        Map<String, Integer> out = new LinkedHashMap<>();
        items.forEach((item, amount) -> out.put("minecraft:" + item, amount));
        return Map.copyOf(out);
    }

    /** O trabalho da profissão, ou {@code null} se ela não produz nada para o estoque. */
    public static Work workOf(String profession) {
        return WORK.get(profession);
    }

    /** Quantas refeições a vila quer ter guardadas. */
    public static int reserve(int population) {
        return population * RESERVE_DAYS;
    }

    /** Roda um dia inteiro da vila: produção, refeições e necessidades. */
    public static DayReport day(CitizenRegistry registry, VillageData village, long now) {
        List<CitizenProfile> members = Villages.members(registry, village);
        VillageStock stock = village.stock();
        int guards = (int) members.stream().filter(member -> member.profession().equals(GUARD)).count();

        int workers = 0;
        int idle = 0;
        int earned = 0;
        boolean mapped = false;
        for (CitizenProfile member : members) {
            Work work = member.isAdult(now) ? WORK.get(member.profession()) : null;
            if (work == null) {
                continue;
            }
            if (!stock.takeAll(work.inputs())) {
                idle++;
                continue;
            }
            workers++;
            mapped |= member.profession().equals(CARTOGRAPHER);
            // Com fome, rende a metade (arredondada para cima, para nunca ser nada).
            boolean hungry = member.needs().hunger() < HUNGRY;
            for (Map.Entry<String, Integer> output : work.outputs().entrySet()) {
                stock.add(output.getKey(), hungry ? (output.getValue() + 1) / 2 : output.getValue());
            }
            int emeralds = hungry ? (work.emeralds() + 1) / 2 : work.emeralds();
            stock.addEmeralds(emeralds);
            earned += emeralds;
        }

        int fed = 0;
        int unfed = 0;
        for (CitizenProfile member : members) {
            boolean ate = stock.eat(member.favoriteFoods()) != null;
            if (ate) {
                fed++;
            } else {
                unfed++;
            }
            member.setNeeds(after(member, ate, guards, members.size()));
        }
        // O cartógrafo que trabalhou hoje traz notícia da vila desconhecida mais próxima.
        Optional<VillageData> discovered = mapped ? Exploration.discover(registry, village) : Optional.empty();
        registry.setDirty();
        return new DayReport(workers, idle, fed, unfed, earned, discovered);
    }

    /**
     * As necessidades depois de um dia. A alimentação sobe com a refeição e cai sem ela; a
     * energia, com uma casa para dormir; a segurança, com guardas para o tamanho da vila; o
     * convívio, com cônjuge e amigos. A satisfação vai atrás da média das outras quatro.
     */
    private static Needs after(CitizenProfile member, boolean ate, int guards, int population) {
        Needs needs = member.needs();
        int hunger = needs.hunger() + (ate ? FED : UNFED);
        int energy = needs.energy() + (member.home().house().isPresent() ? 20 : -10);

        // Um guarda para cada cinco habitantes dá segurança plena; sem guarda nenhum, pouca.
        int safetyTarget = guards == 0 ? 30 : Math.min(100, 50 + 50 * guards * 5 / Math.max(1, population));
        int safety = toward(needs.safety(), safetyTarget, 15);

        long friends = member.social().relations().values().stream().filter(value -> value >= 10).count();
        int socialTarget = Math.min(100, 40 + (member.home().partner().isPresent() ? 20 : 0) + (int) friends * 10);
        int social = toward(needs.social(), socialTarget, 10);

        Needs partial = new Needs(hunger, energy, safety, social, 0);
        int average = (partial.hunger() + partial.energy() + partial.safety() + partial.social()) / 4;
        return new Needs(hunger, energy, safety, social, toward(needs.satisfaction(), average, 10));
    }

    private static int toward(int value, int target, int step) {
        return value < target ? Math.min(target, value + step) : Math.max(target, value - step);
    }

    /**
     * Confere, de segundo em segundo, se o dia virou para as vilas desta dimensão, carregadas ou não,
     * e roda o dia de poucas de cada vez.
     * A vila atrasada recupera poucos dias por vez; depois de cada dia, uma família em crise pode migrar.
     */
    public static void tick(ServerLevel level) {
        if (!Villages.automatic || (level.getGameTime() + 7) % ROUND != 0) {
            return;
        }
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        long now = level.getGameTime();
        long today = now / DAY;
        String dimension = Housing.dimensionOf(level);
        int done = 0;
        for (VillageData village : List.copyOf(registry.villages())) {
            if (!village.dimension().equals(dimension) || village.lastDay() >= today) {
                continue;
            }
            catchUp(registry, village, today, now);
            if (++done >= VILLAGES_PER_ROUND) {
                // As outras ficam para as próximas rodadas: o dia de muitas vilas não cai num tick só.
                break;
            }
        }
    }

    /**
     * Põe a vila em dia: roda os dias que ela perdeu, até o limite de recuperação, e a marca como
     * em dia (os dias além do limite se perdem, de propósito). Cada dia é o dia inteiro: a economia,
     * a migração, a política e a compra. Devolve quantos dias rodou.
     */
    public static int catchUp(CitizenRegistry registry, VillageData village, long today, long now) {
        Config config = Config.get();
        int days = (int) Math.clamp(today - village.lastDay(), 0, config.maxCatchUpDays);
        village.setLastDay(Math.max(today, village.lastDay()));
        for (int n = 0; n < days; n++) {
            day(registry, village, now);
            if (config.migration) {
                Migration.consider(registry, village, now);
            }
            Kingdoms.daily(registry, village, now);
            if (config.trade) {
                Trade.daily(registry, village, now);
            }
        }
        return days;
    }
}
