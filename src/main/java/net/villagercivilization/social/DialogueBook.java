package net.villagercivilization.social;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * O livro de diálogos: os nós de conversa lidos dos arquivos
 * {@code data/<mod>/villagercivilization/dialogue/*.json}, de qualquer pacote de dados. Um nó é uma
 * fala do cidadão com as respostas que o jogador pode dar; cada resposta leva a outro nó, faz uma
 * ação ou encerra a conversa, e pode mexer na opinião dele.
 *
 * <p>Os textos não ficam aqui: a fala do nó {@code x} é a chave de tradução
 * {@code villagercivilization.dialogue.x} (com {@code .1}, {@code .2}... se o nó tem variantes) e a
 * resposta {@code r} dele é {@code villagercivilization.dialogue.x.r}. Um pacote sem tradução pode
 * dar o texto no próprio arquivo, em {@code "text"}.
 *
 * <p>Esta classe não toca no jogo: lê, guarda e escolhe. Quem sabe do mundo é o {@link Dialogue}.
 */
public final class DialogueBook {

    /** O máximo de respostas que a tela de conversa mostra. */
    public static final int MAX_RESPONSES = 6;
    /** Um nó de entrada com esta prioridade ou mais passa na frente de todos os outros. */
    public static final int URGENT = 9;
    /** A opinião mínima para um nó de entrada que não diz a sua: abaixo disso o cidadão é hostil. */
    public static final int DEFAULT_ENTRY_OPINION = -24;

    /**
     * O que se sabe do cidadão e do momento, para escolher a fala.
     *
     * @param traits     os traços marcantes dele
     * @param time       dawn, morning, noon, afternoon, dusk ou night
     * @param weather    clear, rain ou thunder
     * @param village    o que se passa com ele e com a vila dele: low_food, plenty_food, raided, requests,
     *                   knows_village, kingdom, housing_short, growing, is_ruler, player_founder, has_friend,
     *                   e o que as intrigas dizem ({@code near:<marco>}, thefts, is_thief, heist_owner...)
     * @param remembers  o que ele lembra deste jogador: o id da ação (attack_villager, complete_quest...),
     *                   {@code victim:<ação>} se foi com ele, e heard_crime se soube de um crime por outro
     * @param absentDays há quantos dias de jogo ele não fala com este jogador; -1 se nunca falou
     */
    public record Facts(String profession, int opinion, boolean firstMeeting, List<String> traits, String time,
                        String weather, boolean adult, boolean married, boolean hasChildren, boolean homeless,
                        boolean hasVillage, Set<String> village, int absentDays, boolean giftedRecently, Set<String> remembers) {
    }

    /** As condições de um nó ou de uma resposta. O que é nulo não é conferido. */
    public record Conditions(List<String> profession, Integer opinionMin, Integer opinionMax, Boolean firstMeeting,
                             String trait, List<String> time, String weather, Boolean adult, Boolean married,
                             Boolean hasChildren, Boolean homeless, Boolean hasVillage, String village,
                             Integer absentDaysMin, Boolean giftedRecently, String remembers) {

        public static final Conditions NONE = new Conditions(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);

        public boolean match(Facts facts) {
            return (profession == null || profession.contains(facts.profession()))
                    && (opinionMin == null || facts.opinion() >= opinionMin)
                    && (opinionMax == null || facts.opinion() <= opinionMax)
                    && (firstMeeting == null || firstMeeting == facts.firstMeeting())
                    && (trait == null || facts.traits().contains(trait))
                    && (time == null || time.contains(facts.time()))
                    && (weather == null || weather.equals(facts.weather()))
                    && (adult == null || adult == facts.adult())
                    && (married == null || married == facts.married())
                    && (hasChildren == null || hasChildren == facts.hasChildren())
                    && (homeless == null || homeless == facts.homeless())
                    && (hasVillage == null || hasVillage == facts.hasVillage())
                    && (village == null || facts.village().contains(village))
                    && (absentDaysMin == null || facts.absentDays() >= absentDaysMin)
                    && (giftedRecently == null || giftedRecently == facts.giftedRecently())
                    && (remembers == null || facts.remembers().contains(remembers));
        }
    }

    /**
     * Uma resposta do jogador.
     *
     * @param owner    o nó onde ela foi escrita (um nó pode emprestar as respostas de outro)
     * @param next     o nó seguinte; vazio para ficar nas perguntas gerais depois de uma ação
     * @param action   o que o servidor faz: news, about, gossip, advice, favor, mood, work, trade, apologize, close,
     *                 ou uma ação das intrigas ({@code landmark:<marco>}, {@code intrigue:suspect}, {@code reform:<como>},
     *                 {@code heist:<o quê>}, {@code request:accept}); vazio para só seguir
     * @param affinity quanto a resposta mexe na opinião dele
     * @param text     o texto, para pacotes sem tradução; vazio para usar a chave
     */
    public record Response(String owner, String id, String next, String action, int affinity, String text, Conditions when) {
        public String key() {
            return "villagercivilization.dialogue." + owner + "." + id;
        }
    }

    /**
     * Um nó de conversa.
     *
     * @param entry         se pode abrir uma conversa
     * @param priority      quanto pesa no sorteio entre os nós de entrada que servem
     * @param variants      quantas variantes a fala tem; 0 ou 1 para uma só
     * @param responsesFrom outro nó cujas respostas vêm depois das deste
     */
    public record Node(String id, boolean entry, int priority, int variants, String text, Conditions when,
                       List<Response> responses, String responsesFrom) {
        public String key(RandomGenerator random) {
            String key = "villagercivilization.dialogue." + id;
            return variants > 1 ? key + "." + (1 + random.nextInt(variants)) : key;
        }

        /** Um nó que só empresta respostas a outros não tem fala. */
        public boolean spoken() {
            return variants >= 0;
        }
    }

    private static volatile Map<String, Node> nodes = Map.of();

    private DialogueBook() {
    }

    /** Troca o livro inteiro: é o que acontece ao abrir o mundo e a cada {@code /reload}. */
    public static void set(Map<String, Node> loaded) {
        nodes = Map.copyOf(loaded);
    }

    public static Map<String, Node> all() {
        return nodes;
    }

    public static Node get(String id) {
        return nodes.get(id);
    }

    /** Lê um arquivo de diálogos ({@code {"nodes": {...}}}) para dentro de {@code into}; um nó repetido troca o anterior. */
    public static void parse(Reader reader, Map<String, Node> into) {
        JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
        JsonObject list = root.getAsJsonObject("nodes");
        if (list == null) {
            return;
        }
        for (Map.Entry<String, JsonElement> entry : list.entrySet()) {
            JsonObject json = entry.getValue().getAsJsonObject();
            String id = entry.getKey();
            boolean opens = bool(json, "entry", false);
            Conditions when = conditions(json.getAsJsonObject("when"), opens);
            List<Response> responses = new ArrayList<>();
            JsonArray answers = json.getAsJsonArray("responses");
            if (answers != null) {
                for (JsonElement element : answers) {
                    JsonObject answer = element.getAsJsonObject();
                    responses.add(new Response(id, answer.get("id").getAsString(), string(answer, "next"), string(answer, "action"),
                            integer(answer, "affinity", 0), string(answer, "text"), conditions(answer.getAsJsonObject("when"), false)));
                }
            }
            int variants = bool(json, "abstract", false) ? -1 : integer(json, "variants", 1);
            into.put(id, new Node(id, opens, integer(json, "priority", 5), variants, string(json, "text"), when,
                    List.copyOf(responses), string(json, "responses_from")));
        }
    }

    private static Conditions conditions(JsonObject json, boolean entry) {
        if (json == null) {
            return entry ? new Conditions(null, DEFAULT_ENTRY_OPINION, null, null, null, null, null, null, null, null, null, null, null, null, null, null)
                    : Conditions.NONE;
        }
        Integer opinionMin = json.has("opinion_min") ? Integer.valueOf(json.get("opinion_min").getAsInt()) : entry ? DEFAULT_ENTRY_OPINION : null;
        return new Conditions(strings(json, "profession"), opinionMin, optionalInt(json, "opinion_max"), optionalBool(json, "first_meeting"),
                json.has("trait") ? json.get("trait").getAsString() : null, strings(json, "time"),
                json.has("weather") ? json.get("weather").getAsString() : null, optionalBool(json, "adult"), optionalBool(json, "married"),
                optionalBool(json, "has_children"), optionalBool(json, "homeless"), optionalBool(json, "has_village"),
                json.has("village") ? json.get("village").getAsString() : json.has("state") ? json.get("state").getAsString() : null, optionalInt(json, "absent_days_min"),
                optionalBool(json, "gifted_recently"), json.has("remembers") ? json.get("remembers").getAsString() : null);
    }

    private static List<String> strings(JsonObject json, String key) {
        if (!json.has(key)) {
            return null;
        }
        List<String> out = new ArrayList<>();
        if (json.get(key).isJsonArray()) {
            json.getAsJsonArray(key).forEach(element -> out.add(element.getAsString()));
        } else {
            out.add(json.get(key).getAsString());
        }
        return List.copyOf(out);
    }

    private static String string(JsonObject json, String key) {
        return json.has(key) ? json.get(key).getAsString() : "";
    }

    private static boolean bool(JsonObject json, String key, boolean fallback) {
        return json.has(key) ? json.get(key).getAsBoolean() : fallback;
    }

    private static int integer(JsonObject json, String key, int fallback) {
        return json.has(key) ? json.get(key).getAsInt() : fallback;
    }

    private static Integer optionalInt(JsonObject json, String key) {
        return json.has(key) ? Integer.valueOf(json.get(key).getAsInt()) : null;
    }

    private static Boolean optionalBool(JsonObject json, String key) {
        return json.has(key) ? Boolean.valueOf(json.get(key).getAsBoolean()) : null;
    }

    /**
     * A fala que abre a conversa. Dos nós de entrada que servem, um urgente (o primeiro encontro,
     * a hostilidade, a volta depois de muito tempo) passa na frente; entre os outros sorteia-se,
     * com peso pela prioridade, para a profissão aparecer mais que o comentário sobre o tempo.
     */
    public static Node entry(Map<String, Node> book, Facts facts, RandomGenerator random) {
        List<Node> fit = new ArrayList<>();
        int top = Integer.MIN_VALUE;
        for (Node node : book.values()) {
            if (node.entry() && node.spoken() && node.when().match(facts)) {
                fit.add(node);
                top = Math.max(top, node.priority());
            }
        }
        if (fit.isEmpty()) {
            return null;
        }
        if (top >= URGENT) {
            int urgent = top;
            fit.removeIf(node -> node.priority() < urgent);
            return fit.get(random.nextInt(fit.size()));
        }
        int total = 0;
        for (Node node : fit) {
            total += Math.max(1, node.priority() * node.priority());
        }
        int roll = random.nextInt(total);
        for (Node node : fit) {
            roll -= Math.max(1, node.priority() * node.priority());
            if (roll < 0) {
                return node;
            }
        }
        return fit.getLast();
    }

    /** As respostas que o jogador vê num nó: as dele e as do nó de que ele empresta, as que servem, até {@link #MAX_RESPONSES}. */
    public static List<Response> responses(Map<String, Node> book, Node node, Facts facts) {
        List<Response> out = new ArrayList<>();
        for (Response response : node.responses()) {
            if (response.when().match(facts) && out.size() < MAX_RESPONSES) {
                out.add(response);
            }
        }
        Node lender = node.responsesFrom().isEmpty() ? null : book.get(node.responsesFrom());
        if (lender != null) {
            for (Response response : lender.responses()) {
                if (response.when().match(facts) && out.size() < MAX_RESPONSES
                        && out.stream().noneMatch(own -> own.id().equals(response.id()))) {
                    out.add(response);
                }
            }
        }
        return out;
    }

    /** Os defeitos do livro: um destino que não existe, respostas demais, uma ação desconhecida. */
    public static List<String> problems(Map<String, Node> book) {
        Set<String> actions = Set.of("", "news", "about", "gossip", "advice", "favor", "mood", "work", "trade", "apologize", "close");
        List<String> found = new ArrayList<>();
        for (Node node : book.values()) {
            if (!node.responsesFrom().isEmpty() && !book.containsKey(node.responsesFrom())) {
                found.add(node.id() + ": responses_from " + node.responsesFrom() + " não existe");
            }
            int count = node.responses().size() + (book.containsKey(node.responsesFrom()) ? book.get(node.responsesFrom()).responses().size() : 0);
            if (node.spoken() && count == 0) {
                found.add(node.id() + ": não tem respostas");
            }
            long always = node.responses().stream().filter(response -> response.when() == Conditions.NONE).count();
            if (always > MAX_RESPONSES) {
                found.add(node.id() + ": tem " + always + " respostas sem condição, o máximo é " + MAX_RESPONSES);
            }
            for (Response response : node.responses()) {
                if (!actions.contains(response.action()) && !response.action().matches("(landmark|intrigue|reform|heist|request):[a-z_]+")) {
                    found.add(node.id() + "." + response.id() + ": ação desconhecida " + response.action());
                }
                if (!response.next().isEmpty() && (!book.containsKey(response.next()) || !book.get(response.next()).spoken())) {
                    found.add(node.id() + "." + response.id() + ": o destino " + response.next() + " não existe ou não tem fala");
                }
                if (response.next().isEmpty() && response.action().isEmpty()) {
                    found.add(node.id() + "." + response.id() + ": não leva a lugar nenhum");
                }
            }
        }
        return found;
    }
}
