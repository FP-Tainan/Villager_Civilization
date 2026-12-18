package net.villagercivilization;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.villagercivilization.social.DialogueBook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** O livro de diálogos que vai no jar: inteiro, com texto nas duas línguas, e escolhendo a fala certa. */
class DialogueBookTest {

    private static final String[] FILES = {"core", "relationship", "professions", "world", "intrigue"};
    private static final Map<String, DialogueBook.Node> BOOK = new LinkedHashMap<>();

    @BeforeAll
    static void load() throws Exception {
        for (String file : FILES) {
            try (Reader reader = open("/data/villagercivilization/villagercivilization/dialogue/" + file + ".json")) {
                DialogueBook.parse(reader, BOOK);
            }
        }
    }

    private static Reader open(String resource) {
        return new InputStreamReader(DialogueBookTest.class.getResourceAsStream(resource), StandardCharsets.UTF_8);
    }

    private static DialogueBook.Facts facts(String profession, int opinion, boolean firstMeeting, boolean adult) {
        return facts(profession, opinion, firstMeeting, adult, Set.of(), Set.of());
    }

    private static DialogueBook.Facts facts(String profession, int opinion, boolean firstMeeting, boolean adult,
                                            Set<String> state, Set<String> remembers) {
        return new DialogueBook.Facts(profession, opinion, firstMeeting, List.of("calm"), "morning", "clear", adult,
                false, false, false, true, state, firstMeeting ? -1 : 0, false, remembers);
    }

    /** Quem lembra de um crime do jogador cobra o crime; quem governa fala como governante. */
    @Test
    void memoryAndRankChangeTheOpening() {
        Random random = new Random(11);
        Set<String> grudge = new TreeSet<>();
        Set<String> clean = new TreeSet<>();
        for (int n = 0; n < 200; n++) {
            grudge.add(DialogueBook.entry(BOOK, facts("minecraft:farmer", -40, false, true, Set.of(), Set.of("attack_villager")), random).id());
            clean.add(DialogueBook.entry(BOOK, facts("minecraft:farmer", -40, false, true), random).id());
            assertEquals("is_ruler", DialogueBook.entry(BOOK, facts("minecraft:farmer", 10, false, true, Set.of("is_ruler"), Set.of()), random).when().village());
        }
        assertTrue(grudge.contains("crime_assault") && grudge.contains("hostile_greeting"), grudge.toString());
        assertTrue(clean.contains("hostile_greeting"), clean.toString());
        assertTrue(clean.stream().allMatch(id -> BOOK.get(id).when().remembers() == null), clean.toString());
        // Depois do pedido de desculpas a conversa continua nas respostas de quem foi acusado.
        List<String> answers = DialogueBook.responses(BOOK, BOOK.get("crime_assault"),
                facts("minecraft:farmer", -40, false, true)).stream().map(DialogueBook.Response::id).toList();
        assertEquals(List.of("accident", "apologize", "promise", "pay", "unfair", "nothing"), answers);
    }

    @Test
    void theBookHasNoLooseEnds() {
        assertTrue(BOOK.size() > 150, "nós lidos: " + BOOK.size());
        assertEquals(List.of(), DialogueBook.problems(BOOK));
    }

    /** Toda fala e toda resposta tem texto em português e em inglês, e não sobra texto sem dono. */
    @Test
    void everyLineIsWrittenInBothLanguages() throws Exception {
        Set<String> wanted = new TreeSet<>();
        for (DialogueBook.Node node : BOOK.values()) {
            if (node.spoken()) {
                String key = "villagercivilization.dialogue." + node.id();
                if (node.variants() > 1) {
                    for (int n = 1; n <= node.variants(); n++) {
                        wanted.add(key + "." + n);
                    }
                } else {
                    wanted.add(key);
                }
            }
            node.responses().forEach(response -> wanted.add(response.key()));
        }
        for (String language : List.of("pt_br", "en_us")) {
            JsonObject lang;
            try (Reader reader = open("/assets/villagercivilization/lang/" + language + ".json")) {
                lang = JsonParser.parseReader(reader).getAsJsonObject();
            }
            Set<String> written = new TreeSet<>();
            lang.keySet().stream().filter(key -> key.startsWith("villagercivilization.dialogue.")).forEach(written::add);
            Set<String> missing = new TreeSet<>(wanted);
            missing.removeAll(written);
            Set<String> orphans = new TreeSet<>(written);
            orphans.removeAll(wanted);
            assertEquals(Set.of(), missing, language + ": falas sem texto");
            assertEquals(Set.of(), orphans, language + ": textos sem fala");
        }
    }

    @Test
    void theRightLineOpensTheConversation() {
        Random random = new Random(7);
        for (int n = 0; n < 50; n++) {
            assertEquals(Boolean.TRUE, DialogueBook.entry(BOOK, facts("minecraft:librarian", 0, true, true), random).when().firstMeeting());
            DialogueBook.Conditions hostile = DialogueBook.entry(BOOK, facts("minecraft:farmer", -40, false, true), random).when();
            assertTrue(hostile.opinionMax() != null && hostile.opinionMax() <= -25 && hostile.opinionMin() >= -74, hostile.toString());
            DialogueBook.Conditions enemy = DialogueBook.entry(BOOK, facts("minecraft:farmer", -90, true, true), random).when();
            assertTrue(enemy.opinionMax() != null && enemy.opinionMax() <= -75, enemy.toString());
            assertEquals(Boolean.FALSE, DialogueBook.entry(BOOK, facts("minecraft:none", 0, true, false), random).when().adult());
            assertEquals(List.of("villagercivilization:village_guard"),
                    DialogueBook.entry(BOOK, facts("villagercivilization:village_guard", 0, true, true), random).when().profession());
        }
        // Um lavrador conhecido: às vezes fala do ofício, às vezes da hora, nunca do ofício dos outros.
        Set<String> seen = new TreeSet<>();
        for (int n = 0; n < 3000; n++) {
            seen.add(DialogueBook.entry(BOOK, facts("minecraft:farmer", 10, false, true), random).id());
        }
        assertTrue(seen.contains("farmer_greeting"), seen.toString());
        assertTrue(seen.contains("time_morning"), seen.toString());
        assertTrue(seen.contains("trait_calm"), seen.toString());
        assertFalse(seen.contains("smith_greeting") || seen.contains("time_night") || seen.contains("trait_brave")
                || seen.contains("friend_greeting") || seen.contains("first_meeting"), seen.toString());
    }

    /** Boato só de marco que existe; o palerma e o ferreiro roubado passam na frente da conversa de sempre. */
    @Test
    void intriguesSpeakOnlyOfWhatIsThere() {
        Random random = new Random(3);
        Set<String> plain = new TreeSet<>();
        Set<String> mine = new TreeSet<>();
        for (int n = 0; n < 3000; n++) {
            plain.add(DialogueBook.entry(BOOK, facts("minecraft:farmer", 30, false, true), random).id());
            mine.add(DialogueBook.entry(BOOK, facts("minecraft:farmer", 30, false, true, Set.of("near:mineshaft"), Set.of()), random).id());
            assertEquals("thief_fresh", DialogueBook.entry(BOOK, facts("minecraft:nitwit", 0, false, true, Set.of("is_thief", "thief_fresh"), Set.of()), random).when().village());
            assertEquals("heist_holder", DialogueBook.entry(BOOK, facts("minecraft:farmer", 0, false, true, Set.of("heist_holder"), Set.of()), random).when().village());
        }
        assertTrue(plain.stream().allMatch(id -> BOOK.get(id).when().village() == null), plain.toString());
        assertTrue(mine.stream().allMatch(id -> BOOK.get(id).when().village() == null || BOOK.get(id).when().village().equals("near:mineshaft")), mine.toString());
        assertTrue(mine.contains("rumor_mineshaft"), mine.toString());
        assertFalse(mine.contains("rumor_outpost"), mine.toString());
        // O ferreiro só oferece "aqui está" a quem traz a peça; o ladrão só ouve conselho enquanto rouba.
        List<String> empty = DialogueBook.responses(BOOK, BOOK.get("heist_owner_sold"), facts("minecraft:weaponsmith", 0, false, true,
                Set.of("heist_owner", "heist_owner_sold"), Set.of())).stream().map(DialogueBook.Response::id).toList();
        List<String> loaded = DialogueBook.responses(BOOK, BOOK.get("heist_owner_sold"), facts("minecraft:weaponsmith", 0, false, true,
                Set.of("heist_owner", "heist_owner_sold", "has_loot"), Set.of())).stream().map(DialogueBook.Response::id).toList();
        assertFalse(empty.contains("return"), empty.toString());
        assertEquals("return", loaded.getFirst());
        List<String> quiet = DialogueBook.responses(BOOK, BOOK.get("thief_accused"), facts("minecraft:nitwit", 0, false, true,
                Set.of("thief_quiet"), Set.of())).stream().map(DialogueBook.Response::id).toList();
        assertEquals(List.of("questions", "bye"), quiet);
    }

    @Test
    void responsesFollowTheConditions() {
        DialogueBook.Node hub = BOOK.get("hub");
        assertNotNull(hub);
        List<String> adult = DialogueBook.responses(BOOK, hub, facts("minecraft:farmer", 0, false, true)).stream().map(DialogueBook.Response::id).toList();
        List<String> child = DialogueBook.responses(BOOK, hub, facts("minecraft:none", 0, false, false)).stream().map(DialogueBook.Response::id).toList();
        assertTrue(adult.contains("favor"), adult.toString());
        assertFalse(child.contains("favor"), child.toString());
        // As respostas emprestadas vêm depois das do próprio nó, e a tela nunca recebe mais do que cabe.
        List<DialogueBook.Response> farmer = DialogueBook.responses(BOOK, BOOK.get("farmer_greeting"), facts("minecraft:farmer", 0, false, true));
        assertEquals("harvest", farmer.getFirst().id());
        assertEquals("bye", farmer.getLast().id());
        for (DialogueBook.Node node : BOOK.values()) {
            assertTrue(DialogueBook.responses(BOOK, node, facts("minecraft:librarian", 60, false, true)).size() <= DialogueBook.MAX_RESPONSES, node.id());
        }
    }
}
