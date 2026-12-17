package net.villagercivilization.kingdom;

import net.villagercivilization.Config;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.VitalState;
import net.villagercivilization.economy.Economy;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.road.VillageLinks;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Os reinos (seção 09). Uma vila independente que cresce o bastante funda um reino e vira a
 * capital dele ("uma vila independente poderá, em fase avançada, formar um reino próprio"). A
 * vila independente menor que tem estrada ou porto até uma vila de um reino entra nele. As outras
 * continuam independentes: terras livres.
 *
 * <p>O governante é o adulto mais velho da capital. Dois reinos passam a ter relação quando uma
 * vila de um sabe de uma vila do outro. A nota da relação sobe com o comércio, cai com os assaltos
 * nas estradas entre eles, e volta aos poucos para o neutro quando nada acontece.
 */
public final class Kingdoms {

    /** A população com que uma vila independente funda um reino, se a configuração não disser outra. */
    public static final int FOUNDING_POPULATION = 8;
    /** O que cada carga entregue entre dois reinos rende à relação, e o que um assalto custa. */
    public static final int TRADE_BONUS = 3;
    public static final int RAID_PENALTY = -8;

    private static final String GUARD = "villagercivilization:village_guard";
    private static final String[] STARTS = {"El", "Val", "Mar", "Nor", "Aur", "Bel", "Cal", "Dor", "Fen", "Gal", "Lun", "Tor", "Ar", "Sil"};
    private static final String[] MIDDLES = {"do", "o", "an", "e", "i", "a", "en", "u"};
    private static final String[] ENDS = {"ria", "dia", "lia", "nia", "via", "ron", "mar", "dor", "gard", "heim"};

    private Kingdoms() {
    }

    // ------------------------------------------------------------------ consultas

    public static Optional<KingdomData> kingdomOf(CitizenRegistry registry, VillageData village) {
        return village.kingdom().flatMap(registry::findKingdom);
    }

    /** As vilas do reino, com a capital na frente. */
    public static List<VillageData> villagesOf(CitizenRegistry registry, KingdomData kingdom) {
        return registry.villages().stream()
                .filter(village -> village.kingdom().filter(kingdom.id()::equals).isPresent())
                .sorted(Comparator.comparing(village -> !village.id().equals(kingdom.capital())))
                .toList();
    }

    /**
     * Como duas vilas se tratam: as do mesmo reino, como aliadas; uma independente, como neutra
     * com todas; as de reinos diferentes, conforme a relação entre os reinos.
     */
    public static Relation between(CitizenRegistry registry, VillageData a, VillageData b) {
        KingdomData mine = kingdomOf(registry, a).orElse(null);
        KingdomData theirs = kingdomOf(registry, b).orElse(null);
        if (mine == null || theirs == null) {
            return Relation.NEUTRAL;
        }
        return mine == theirs ? Relation.ALLIANCE : Relation.of(mine.score(theirs.id()));
    }

    /**
     * Se a vila trata o jogador como inimigo por causa do reino dele: ele fundou uma vila de um
     * reino hostil ao dela. Os guardas o expulsam, como a quem tem a reputação no chão.
     */
    public static boolean hostileTo(CitizenRegistry registry, VillageData village, UUID player) {
        KingdomData mine = kingdomOf(registry, village).orElse(null);
        if (mine == null) {
            return false;
        }
        for (VillageData other : registry.villages()) {
            if (other.founder().filter(player::equals).isPresent() && other != village
                    && between(registry, village, other) == Relation.HOSTILITY) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ fundar, entrar, sair

    /** Funda um reino com a vila por capital. Sem nome, ou com um nome já usado, o reino ganha um nome gerado. */
    public static KingdomData found(CitizenRegistry registry, VillageData capital, String name, long now) {
        Set<String> taken = registry.kingdoms().stream().map(KingdomData::name).collect(Collectors.toSet());
        String chosen = name == null ? "" : name.strip();
        if (chosen.isEmpty() || taken.contains(chosen)) {
            chosen = generateName(capital.id().getLeastSignificantBits() ^ now, taken);
        }
        KingdomData kingdom = new KingdomData(UUID.randomUUID(), chosen, capital.id(), Optional.empty(), now,
                java.util.Map.of(), now / Economy.DAY);
        registry.addKingdom(kingdom);
        capital.setKingdom(Optional.of(kingdom.id()));
        govern(registry, kingdom, now);
        registry.setDirty();
        return kingdom;
    }

    public static void join(CitizenRegistry registry, VillageData village, KingdomData kingdom) {
        village.setKingdom(Optional.of(kingdom.id()));
        registry.setDirty();
    }

    /** Um nome de reino que ainda não existe. */
    public static String generateName(long seed, Set<String> taken) {
        Random random = new Random(seed);
        for (int tries = 0; tries < 64; tries++) {
            String name = STARTS[random.nextInt(STARTS.length)] + MIDDLES[random.nextInt(MIDDLES.length)] + ENDS[random.nextInt(ENDS.length)];
            if (!taken.contains(name)) {
                return name;
            }
        }
        return "Reino " + (taken.size() + 1);
    }

    // ------------------------------------------------------------------ o dia

    /**
     * O dia político de uma vila, depois do dia da economia. A independente entra no reino a que
     * está ligada, ou funda o dela se já é grande. A capital cuida do governo do reino.
     */
    public static void daily(CitizenRegistry registry, VillageData village, long now) {
        if (!Config.get().kingdoms) {
            return;
        }
        KingdomData kingdom = kingdomOf(registry, village).orElse(null);
        if (kingdom == null && village.kingdom().isPresent()) {
            // O reino acabou: a vila volta a ser independente.
            village.setKingdom(Optional.empty());
            registry.setDirty();
        }
        if (kingdom == null) {
            kingdom = neighbourKingdom(registry, village).orElse(null);
            if (kingdom != null) {
                join(registry, village, kingdom);
            } else if (Villages.members(registry, village).size() >= Config.get().foundingPopulation) {
                kingdom = found(registry, village, "", now);
            }
        }
        if (kingdom == null) {
            return;
        }
        KingdomData realm = kingdom;
        if (registry.findVillage(realm.capital()).filter(capital -> capital.kingdom().filter(realm.id()::equals).isPresent()).isEmpty()) {
            // A capital sumiu: a maior vila que restou assume.
            villagesOf(registry, realm).stream()
                    .max(Comparator.comparingInt(left -> Villages.members(registry, left).size()))
                    .ifPresent(heir -> realm.setCapital(heir.id()));
            registry.setDirty();
        }
        meet(registry, village, realm);
        if (realm.capital().equals(village.id())) {
            govern(registry, realm, now);
        }
    }

    /** O reino da vila ligada mais próxima pelo caminho, se alguma vila ligada tem reino. */
    private static Optional<KingdomData> neighbourKingdom(CitizenRegistry registry, VillageData village) {
        return village.links().all().stream()
                .sorted(Comparator.comparingInt(VillageLinks.Link::length))
                .map(link -> registry.findVillage(link.to()).flatMap(other -> kingdomOf(registry, other)))
                .flatMap(Optional::stream).findFirst();
    }

    /** O reino passa a ter relação com os reinos das vilas que esta vila conhece. */
    private static void meet(CitizenRegistry registry, VillageData village, KingdomData kingdom) {
        for (UUID known : village.known()) {
            KingdomData other = registry.findVillage(known).flatMap(found -> kingdomOf(registry, found)).orElse(null);
            if (other != null && other != kingdom && !kingdom.knows(other.id())) {
                kingdom.setScore(other.id(), 0);
                other.setScore(kingdom.id(), other.score(kingdom.id()));
                registry.setDirty();
            }
        }
    }

    /**
     * O governo: confirma o governante (o adulto mais velho da capital, se o atual morreu ou se
     * mudou) e, uma vez por dia, deixa as relações voltarem um ponto para o neutro. Os reinos que
     * acabaram são esquecidos.
     */
    public static void govern(CitizenRegistry registry, KingdomData kingdom, long now) {
        VillageData capital = registry.findVillage(kingdom.capital()).orElse(null);
        if (capital != null) {
            List<CitizenProfile> people = Villages.members(registry, capital);
            boolean reigning = kingdom.ruler().flatMap(registry::find)
                    .filter(ruler -> ruler.state() == VitalState.ALIVE && people.contains(ruler)).isPresent();
            if (!reigning) {
                Optional<UUID> heir = people.stream()
                        .filter(person -> person.isAdult(now) && !person.profession().equals(GUARD))
                        .min(Comparator.comparingLong(CitizenProfile::birthTime)).map(CitizenProfile::id);
                if (!heir.equals(kingdom.ruler())) {
                    kingdom.setRuler(heir);
                    registry.setDirty();
                }
            }
        }
        long today = now / Economy.DAY;
        if (kingdom.lastDay() >= today) {
            return;
        }
        kingdom.setLastDay(today);
        for (java.util.Map.Entry<UUID, Integer> relation : kingdom.relations().entrySet()) {
            KingdomData other = registry.findKingdom(relation.getKey()).orElse(null);
            if (other == null) {
                kingdom.forget(relation.getKey());
            } else if (relation.getValue() != 0 && kingdom.id().compareTo(other.id()) < 0) {
                // Cada par uma vez só por dia: quem tem o id menor é que mexe.
                adjust(registry, kingdom, other, relation.getValue() > 0 ? -1 : 1);
            }
        }
        registry.setDirty();
    }

    // ------------------------------------------------------------------ diplomacia

    /** Muda a nota da relação entre dois reinos, nos dois ao mesmo tempo. */
    public static void adjust(CitizenRegistry registry, KingdomData a, KingdomData b, int delta) {
        if (a == b) {
            return;
        }
        int score = Math.clamp(a.score(b.id()) + delta, Relation.MIN, Relation.MAX);
        a.setScore(b.id(), score);
        b.setScore(a.id(), score);
        registry.setDirty();
    }

    /** O mesmo, a partir de duas vilas; não faz nada se elas são do mesmo reino ou alguma é independente. */
    public static void adjust(CitizenRegistry registry, VillageData a, VillageData b, int delta) {
        KingdomData mine = kingdomOf(registry, a).orElse(null);
        KingdomData theirs = kingdomOf(registry, b).orElse(null);
        if (mine != null && theirs != null) {
            adjust(registry, mine, theirs, delta);
        }
    }

    /** Tira dos reinos os que ficaram sem vila nenhuma. */
    public static void prune(CitizenRegistry registry) {
        for (KingdomData kingdom : List.copyOf(registry.kingdoms())) {
            if (villagesOf(registry, kingdom).isEmpty()) {
                registry.removeKingdom(kingdom.id());
            }
        }
    }
}
