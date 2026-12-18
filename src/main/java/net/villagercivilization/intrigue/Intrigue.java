package net.villagercivilization.intrigue;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.villagercivilization.citizen.CitizenProfile;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * O que anda acontecendo de torto numa vila, e o que há de curioso em volta dela: os marcos que
 * existem de verdade por perto (é deles que saem os boatos), os furtos do palerma e a peça
 * roubada do ferreiro. Vai salvo no registro, uma por vila.
 */
public final class Intrigue {

    /**
     * A peça roubada do ferreiro.
     *
     * @param owner         o ferreiro
     * @param item          sword, pickaxe ou chestplate
     * @param bandits       levada pelos saqueadores da estrada; senão, furtada pelo palerma e vendida em outra vila
     * @param holder        quem comprou, na outra vila
     * @param holderVillage a vila de quem comprou
     * @param hunter        o jogador que prometeu recuperar
     * @param loose         a peça já saiu da mão de quem a tinha: está com um jogador ou no chão
     */
    public record Heist(UUID id, UUID owner, String item, boolean bandits, Optional<UUID> holder, Optional<UUID> holderVillage,
                        long stolenAt, Optional<UUID> hunter, boolean loose) {

        public static final Codec<Heist> CODEC = RecordCodecBuilder.create(i -> i.group(
                CitizenProfile.UUID_CODEC.fieldOf("id").forGetter(Heist::id),
                CitizenProfile.UUID_CODEC.fieldOf("owner").forGetter(Heist::owner),
                Codec.STRING.fieldOf("item").forGetter(Heist::item),
                Codec.BOOL.optionalFieldOf("bandits", false).forGetter(Heist::bandits),
                CitizenProfile.UUID_CODEC.optionalFieldOf("holder").forGetter(Heist::holder),
                CitizenProfile.UUID_CODEC.optionalFieldOf("holder_village").forGetter(Heist::holderVillage),
                Codec.LONG.fieldOf("stolen_at").forGetter(Heist::stolenAt),
                CitizenProfile.UUID_CODEC.optionalFieldOf("hunter").forGetter(Heist::hunter),
                Codec.BOOL.optionalFieldOf("loose", false).forGetter(Heist::loose)
        ).apply(i, Heist::new));

        public Heist withHunter(UUID player) {
            return new Heist(id, owner, item, bandits, holder, holderVillage, stolenAt, Optional.of(player), loose);
        }

        public Heist released() {
            return new Heist(id, owner, item, bandits, holder, holderVillage, stolenAt, hunter, true);
        }
    }

    public static final Codec<Intrigue> CODEC = RecordCodecBuilder.create(i -> i.group(
            CitizenProfile.UUID_CODEC.fieldOf("village").forGetter(Intrigue::village),
            Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("landmarks", Map.of()).forGetter(intrigue -> Map.copyOf(intrigue.landmarks)),
            Codec.INT.optionalFieldOf("survey_step", 0).forGetter(Intrigue::surveyStep),
            Codec.LONG.optionalFieldOf("last_theft", 0L).forGetter(Intrigue::lastTheft),
            Codec.LONG.optionalFieldOf("quiet_until", 0L).forGetter(Intrigue::quietUntil),
            Codec.INT.optionalFieldOf("thefts", 0).forGetter(Intrigue::thefts),
            Codec.INT.optionalFieldOf("reforms", 0).forGetter(Intrigue::reforms),
            CitizenProfile.UUID_CODEC.optionalFieldOf("reformer").forGetter(Intrigue::reformer),
            Codec.LONG.optionalFieldOf("last_roll", 0L).forGetter(Intrigue::lastRoll),
            Heist.CODEC.optionalFieldOf("heist").forGetter(Intrigue::heist),
            Codec.LONG.optionalFieldOf("wedding_at", 0L).forGetter(Intrigue::weddingAt),
            CitizenProfile.UUID_CODEC.listOf().optionalFieldOf("wedding", List.of()).forGetter(Intrigue::wedding),
            Codec.LONG.optionalFieldOf("death_at", 0L).forGetter(Intrigue::deathAt),
            CitizenProfile.UUID_CODEC.optionalFieldOf("death").forGetter(Intrigue::death)
    ).apply(i, Intrigue::new));

    private final UUID village;
    /** Os marcos perto da vila: o id (mineshaft, outpost...) e a posição empacotada. */
    private final Map<String, Long> landmarks = new LinkedHashMap<>();
    private int surveyStep;
    private long lastTheft;
    private long quietUntil;
    private int thefts;
    private int reforms;
    private Optional<UUID> reformer;
    private long lastRoll;
    private Optional<Heist> heist;
    /** O último casamento e a última morte da vila: é o que os vizinhos comentam por uns dias. */
    private long weddingAt;
    private List<UUID> wedding;
    private long deathAt;
    private Optional<UUID> death;

    public Intrigue(UUID village) {
        this(village, Map.of(), 0, 0L, 0L, 0, 0, Optional.empty(), 0L, Optional.empty(), 0L, List.of(), 0L, Optional.empty());
    }

    private Intrigue(UUID village, Map<String, Long> landmarks, int surveyStep, long lastTheft, long quietUntil, int thefts,
                     int reforms, Optional<UUID> reformer, long lastRoll, Optional<Heist> heist,
                     long weddingAt, List<UUID> wedding, long deathAt, Optional<UUID> death) {
        this.weddingAt = weddingAt;
        this.wedding = List.copyOf(wedding);
        this.deathAt = deathAt;
        this.death = death;
        this.village = village;
        this.landmarks.putAll(landmarks);
        this.surveyStep = surveyStep;
        this.lastTheft = lastTheft;
        this.quietUntil = quietUntil;
        this.thefts = thefts;
        this.reforms = reforms;
        this.reformer = reformer;
        this.lastRoll = lastRoll;
        this.heist = heist;
    }

    public UUID village() {
        return village;
    }

    public Map<String, Long> landmarks() {
        return landmarks;
    }

    /** Quantos tipos de marco já foram procurados em volta da vila. */
    public int surveyStep() {
        return surveyStep;
    }

    public void setSurveyStep(int surveyStep) {
        this.surveyStep = surveyStep;
    }

    /** Tick de jogo do último furto do palerma; 0 se nunca houve. */
    public long lastTheft() {
        return lastTheft;
    }

    /** Até quando o palerma fica quieto, por ter sido convencido. */
    public long quietUntil() {
        return quietUntil;
    }

    public int thefts() {
        return thefts;
    }

    /** Quantas vezes ele já prometeu parar. */
    public int reforms() {
        return reforms;
    }

    /** O jogador que o convenceu da última vez. */
    public Optional<UUID> reformer() {
        return reformer;
    }

    public void stole(long now) {
        this.lastTheft = now;
        this.thefts++;
    }

    public void reform(long until, UUID player) {
        this.quietUntil = until;
        this.reforms++;
        this.reformer = Optional.of(player);
    }

    /** Tick de jogo do último sorteio diário (o assalto dos saqueadores ao ferreiro). */
    public long lastRoll() {
        return lastRoll;
    }

    public void setLastRoll(long lastRoll) {
        this.lastRoll = lastRoll;
    }

    public long weddingAt() {
        return weddingAt;
    }

    /** Os dois que se casaram por último; vazio se ainda não houve casamento. */
    public List<UUID> wedding() {
        return wedding;
    }

    public void wed(UUID first, UUID second, long now) {
        this.wedding = List.of(first, second);
        this.weddingAt = now;
    }

    public long deathAt() {
        return deathAt;
    }

    public Optional<UUID> death() {
        return death;
    }

    public void died(UUID citizen, long now) {
        this.death = Optional.of(citizen);
        this.deathAt = now;
    }

    public Optional<Heist> heist() {
        return heist;
    }

    public void setHeist(Optional<Heist> heist) {
        this.heist = heist;
    }
}
