package net.villagercivilization.kingdom;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.villagercivilization.citizen.CitizenProfile;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Um reino (seção 09): um nome, uma capital, um governante e as relações com os outros reinos.
 * As vilas do reino não ficam listadas aqui: cada vila guarda de que reino é, e a lista é contada.
 * A fronteira do reino é a soma dos territórios das vilas dele.
 */
public final class KingdomData {

    private static final Codec<Map<UUID, Integer>> RELATIONS = Codec.unboundedMap(Codec.STRING, Codec.INT).xmap(
            saved -> {
                Map<UUID, Integer> relations = new LinkedHashMap<>();
                saved.forEach((id, score) -> relations.put(UUID.fromString(id), score));
                return relations;
            },
            relations -> {
                Map<String, Integer> saved = new LinkedHashMap<>();
                relations.forEach((id, score) -> saved.put(id.toString(), score));
                return saved;
            });

    public static final Codec<KingdomData> CODEC = RecordCodecBuilder.create(i -> i.group(
            CitizenProfile.UUID_CODEC.fieldOf("id").forGetter(KingdomData::id),
            Codec.STRING.fieldOf("name").forGetter(KingdomData::name),
            CitizenProfile.UUID_CODEC.fieldOf("capital").forGetter(KingdomData::capital),
            CitizenProfile.UUID_CODEC.optionalFieldOf("ruler").forGetter(KingdomData::ruler),
            Codec.LONG.optionalFieldOf("founded_at", 0L).forGetter(KingdomData::foundedAt),
            RELATIONS.optionalFieldOf("relations", Map.of()).forGetter(kingdom -> kingdom.relations),
            Codec.LONG.optionalFieldOf("last_day", -1L).forGetter(KingdomData::lastDay)
    ).apply(i, KingdomData::new));

    private final UUID id;
    private String name;
    private UUID capital;
    private Optional<UUID> ruler;
    private final long foundedAt;
    private final Map<UUID, Integer> relations = new LinkedHashMap<>();
    private long lastDay;

    public KingdomData(UUID id, String name, UUID capital, Optional<UUID> ruler, long foundedAt, Map<UUID, Integer> relations, long lastDay) {
        this.id = id;
        this.name = name;
        this.capital = capital;
        this.ruler = ruler;
        this.foundedAt = foundedAt;
        this.relations.putAll(relations);
        this.lastDay = lastDay;
    }

    public UUID id() {
        return id;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    /** A vila capital. */
    public UUID capital() {
        return capital;
    }

    public void setCapital(UUID capital) {
        this.capital = capital;
    }

    /** O cidadão que governa (UUID lógico); mora na capital. */
    public Optional<UUID> ruler() {
        return ruler;
    }

    public void setRuler(Optional<UUID> ruler) {
        this.ruler = ruler;
    }

    public long foundedAt() {
        return foundedAt;
    }

    /** Os reinos que este conhece, cada um com a nota da relação (-100 a 100). */
    public Map<UUID, Integer> relations() {
        return Map.copyOf(relations);
    }

    public boolean knows(UUID kingdom) {
        return relations.containsKey(kingdom);
    }

    public int score(UUID kingdom) {
        return relations.getOrDefault(kingdom, 0);
    }

    public void setScore(UUID kingdom, int score) {
        relations.put(kingdom, Math.clamp(score, Relation.MIN, Relation.MAX));
    }

    public void forget(UUID kingdom) {
        relations.remove(kingdom);
    }

    /** O último dia em que o governo do reino rodou. */
    public long lastDay() {
        return lastDay;
    }

    public void setLastDay(long lastDay) {
        this.lastDay = lastDay;
    }
}
