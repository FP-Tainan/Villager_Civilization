package net.villagercivilization.citizen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.villagercivilization.reputation.ReputationLevel;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * O cidadão lógico: a fonte de verdade sobre um aldeão (seções 02 e 11).
 * O {@link #id()} é o UUID lógico e nunca muda; a entidade física é só o corpo dele
 * enquanto o chunk está carregado e pode ser trocada sem perder a pessoa.
 */
public final class CitizenProfile {

    /** Ticks de jogo por ano de vida: 20 dias de Minecraft. Vai virar configuração. */
    public static final long TICKS_PER_YEAR = 24000L * 20L;

    /** Idade, em anos, em que um cidadão passa a ser adulto. */
    public static final int ADULT_AGE = 18;

    public static final Codec<UUID> UUID_CODEC = Codec.STRING.xmap(UUID::fromString, UUID::toString);

    public static final Codec<CitizenProfile> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUID_CODEC.fieldOf("id").forGetter(CitizenProfile::id),
            UUID_CODEC.optionalFieldOf("entity").forGetter(CitizenProfile::entityId),
            Codec.STRING.fieldOf("first_name").forGetter(CitizenProfile::firstName),
            Codec.STRING.fieldOf("surname").forGetter(CitizenProfile::surname),
            Gender.CODEC.fieldOf("gender").forGetter(CitizenProfile::gender),
            Codec.LONG.fieldOf("birth_time").forGetter(CitizenProfile::birthTime),
            Codec.STRING.optionalFieldOf("origin", "").forGetter(CitizenProfile::origin),
            VitalState.CODEC.optionalFieldOf("state", VitalState.ALIVE).forGetter(CitizenProfile::state),
            Codec.STRING.optionalFieldOf("profession", "minecraft:none").forGetter(CitizenProfile::profession),
            Personality.CODEC.fieldOf("personality").forGetter(CitizenProfile::personality),
            Codec.STRING.listOf().optionalFieldOf("favorite_foods", List.of()).forGetter(CitizenProfile::favoriteFoods),
            Codec.STRING.optionalFieldOf("favorite_activity", "").forGetter(CitizenProfile::favoriteActivity),
            Needs.CODEC.optionalFieldOf("needs", Needs.FULL).forGetter(CitizenProfile::needs),
            Codec.unboundedMap(UUID_CODEC, Codec.INT).optionalFieldOf("reputation", Map.of()).forGetter(CitizenProfile::reputation),
            SocialState.CODEC.optionalFieldOf("social").forGetter(profile -> Optional.of(profile.social)),
            HomeState.CODEC.optionalFieldOf("home").forGetter(profile -> Optional.of(profile.home))
    ).apply(i, CitizenProfile::new));

    private final UUID id;
    private Optional<UUID> entityId;
    private final String firstName;
    private String surname;
    private final Gender gender;
    private long birthTime;
    private String origin;
    private VitalState state;
    private String profession;
    private final Personality personality;
    private final List<String> favoriteFoods;
    private final String favoriteActivity;
    private Needs needs;
    private final Map<UUID, Integer> reputation;
    private final SocialState social;
    private final HomeState home;

    public CitizenProfile(UUID id, Optional<UUID> entityId, String firstName, String surname, Gender gender,
                          long birthTime, String origin, VitalState state, String profession,
                          Personality personality, List<String> favoriteFoods, String favoriteActivity,
                          Needs needs, Map<UUID, Integer> reputation, Optional<SocialState> social, Optional<HomeState> home) {
        this.id = id;
        this.entityId = entityId;
        this.firstName = firstName;
        this.surname = surname;
        this.gender = gender;
        this.birthTime = birthTime;
        this.origin = origin;
        this.state = state;
        this.profession = profession;
        this.personality = personality;
        this.favoriteFoods = List.copyOf(favoriteFoods);
        this.favoriteActivity = favoriteActivity;
        this.needs = needs;
        this.reputation = new HashMap<>(reputation);
        this.social = social.orElseGet(SocialState::new);
        this.home = home.orElseGet(HomeState::new);
    }

    public UUID id() {
        return id;
    }

    /** UUID da entidade que hoje representa este cidadão, se alguma já o representou. */
    public Optional<UUID> entityId() {
        return entityId;
    }

    public void setEntityId(UUID entityId) {
        this.entityId = Optional.of(entityId);
    }

    public String firstName() {
        return firstName;
    }

    public String surname() {
        return surname;
    }

    /** O sobrenome muda com o casamento (0.3). */
    public void setSurname(String surname) {
        this.surname = surname;
    }

    public String fullName() {
        return firstName + " " + surname;
    }

    public Gender gender() {
        return gender;
    }

    /** Tick de jogo do nascimento. É negativo para quem já era adulto quando o mundo começou. */
    public long birthTime() {
        return birthTime;
    }

    /** Acerta o nascimento quando o corpo e o registro discordam (o aldeão que virou adulto, por exemplo). */
    public void setBirthTime(long birthTime) {
        this.birthTime = birthTime;
    }

    public boolean isAdult(long gameTime) {
        return ageYears(gameTime) >= ADULT_AGE;
    }

    public int ageYears(long gameTime) {
        return (int) Math.max(0, (gameTime - birthTime) / TICKS_PER_YEAR);
    }

    /** Nome do lugar de origem; vazio enquanto as vilas não têm nome (0.4). */
    public String origin() {
        return origin;
    }

    /** A terra do cidadão: o nome da primeira vila de que ele foi. */
    public void setOrigin(String origin) {
        this.origin = origin;
    }

    public VitalState state() {
        return state;
    }

    public void setState(VitalState state) {
        this.state = state;
        Membership.changed();
    }

    /**
     * Id de registro da profissão ({@code minecraft:farmer}, {@code thaumcraft:...}).
     * É uma cópia do que a entidade diz, para a ficha funcionar com o chunk descarregado
     * e com profissões de qualquer mod.
     */
    public String profession() {
        return profession;
    }

    public void setProfession(String profession) {
        this.profession = profession;
    }

    public Personality personality() {
        return personality;
    }

    /** Ids de item das comidas preferidas. */
    public List<String> favoriteFoods() {
        return favoriteFoods;
    }

    /** Chave da atividade preferida ({@code villagercivilization.activity.<chave>}). */
    public String favoriteActivity() {
        return favoriteActivity;
    }

    public Needs needs() {
        return needs;
    }

    public void setNeeds(Needs needs) {
        this.needs = needs;
    }

    /** Casa e família. */
    public HomeState home() {
        return home;
    }

    /** Memórias, amizades com outros cidadãos e presentes recebidos. */
    public SocialState social() {
        return social;
    }

    /** Opinião por UUID de jogador. Cópia só de leitura; mude com {@link #addReputation}. */
    public Map<UUID, Integer> reputation() {
        return Map.copyOf(reputation);
    }

    public int reputationOf(UUID player) {
        return reputation.getOrDefault(player, 0);
    }

    public ReputationLevel levelOf(UUID player) {
        return ReputationLevel.of(reputationOf(player));
    }

    /** Soma à opinião sobre o jogador, dentro de -100..+100, e devolve o novo valor. */
    public int addReputation(UUID player, int delta) {
        return setReputation(player, reputationOf(player) + delta);
    }

    public int setReputation(UUID player, int value) {
        int clamped = ReputationLevel.clamp(value);
        if (clamped == 0) {
            reputation.remove(player);
        } else {
            reputation.put(player, clamped);
        }
        return clamped;
    }
}
