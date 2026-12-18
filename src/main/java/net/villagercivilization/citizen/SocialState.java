package net.villagercivilization.citizen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.villagercivilization.memory.Memory;
import net.villagercivilization.reputation.ReputationLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A vida social de um cidadão (0.2): o que ele lembra, de quem gosta entre os outros cidadãos
 * e quando recebeu o último presente de cada jogador.
 */
public final class SocialState {

    /** Quantas memórias um cidadão guarda; passando disso, esquece a mais antiga. */
    public static final int MAX_MEMORIES = 48;

    public static final Codec<SocialState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Memory.CODEC.listOf().optionalFieldOf("memories", List.of()).forGetter(SocialState::memories),
            Codec.unboundedMap(CitizenProfile.UUID_CODEC, Codec.INT).optionalFieldOf("relations", Map.of()).forGetter(SocialState::relations),
            Codec.unboundedMap(CitizenProfile.UUID_CODEC, Codec.LONG).optionalFieldOf("last_gifts", Map.of()).forGetter(state -> Map.copyOf(state.lastGifts)),
            Codec.unboundedMap(CitizenProfile.UUID_CODEC, Codec.LONG).optionalFieldOf("last_talks", Map.of()).forGetter(state -> Map.copyOf(state.lastTalks)),
            Codec.unboundedMap(CitizenProfile.UUID_CODEC, Codec.LONG).optionalFieldOf("last_favors", Map.of()).forGetter(state -> Map.copyOf(state.lastFavors)),
            Codec.unboundedMap(CitizenProfile.UUID_CODEC, Codec.LONG).optionalFieldOf("last_seen", Map.of()).forGetter(state -> Map.copyOf(state.lastSeen))
    ).apply(i, SocialState::new));

    private final List<Memory> memories;
    private final Map<UUID, Integer> relations;
    private final Map<UUID, Long> lastGifts;
    private final Map<UUID, Long> lastTalks;
    private final Map<UUID, Long> lastFavors;
    private final Map<UUID, Long> lastSeen;

    public SocialState() {
        this(List.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
    }

    private SocialState(List<Memory> memories, Map<UUID, Integer> relations, Map<UUID, Long> lastGifts,
                        Map<UUID, Long> lastTalks, Map<UUID, Long> lastFavors, Map<UUID, Long> lastSeen) {
        this.lastSeen = new HashMap<>(lastSeen);
        this.memories = new ArrayList<>(memories);
        this.relations = new HashMap<>(relations);
        this.lastGifts = new HashMap<>(lastGifts);
        this.lastTalks = new HashMap<>(lastTalks);
        this.lastFavors = new HashMap<>(lastFavors);
    }

    /** Tick de jogo da última conversa com este jogador que rendeu opinião, ou {@code Long.MIN_VALUE}. */
    public long lastTalkWith(UUID player) {
        return lastTalks.getOrDefault(player, Long.MIN_VALUE);
    }

    public void setLastTalk(UUID player, long gameTime) {
        lastTalks.put(player, gameTime);
    }

    /** Tick de jogo da última vez que este jogador puxou conversa, ou {@code Long.MIN_VALUE} se nunca. */
    public long lastSeen(UUID player) {
        return lastSeen.getOrDefault(player, Long.MIN_VALUE);
    }

    public void setLastSeen(UUID player, long gameTime) {
        lastSeen.put(player, gameTime);
    }

    /** Tick de jogo do último favor feito a este jogador, ou {@code Long.MIN_VALUE}. */
    public long lastFavorTo(UUID player) {
        return lastFavors.getOrDefault(player, Long.MIN_VALUE);
    }

    public void setLastFavor(UUID player, long gameTime) {
        lastFavors.put(player, gameTime);
    }

    /** Da mais antiga para a mais nova. Cópia só de leitura. */
    public List<Memory> memories() {
        return List.copyOf(memories);
    }

    public boolean knows(UUID event) {
        for (Memory memory : memories) {
            if (memory.event().equals(event)) {
                return true;
            }
        }
        return false;
    }

    /** Guarda a memória, se o acontecimento ainda não era conhecido. Devolve se aprendeu algo novo. */
    public boolean remember(Memory memory) {
        if (knows(memory.event())) {
            return false;
        }
        memories.add(memory);
        while (memories.size() > MAX_MEMORIES) {
            memories.removeFirst();
        }
        return true;
    }

    /** Amizade com outros cidadãos, por UUID lógico, de -100 a +100. Cópia só de leitura. */
    public Map<UUID, Integer> relations() {
        return Map.copyOf(relations);
    }

    public int relationOf(UUID citizen) {
        return relations.getOrDefault(citizen, 0);
    }

    public int addRelation(UUID citizen, int delta) {
        int value = ReputationLevel.clamp(relationOf(citizen) + delta);
        if (value == 0) {
            relations.remove(citizen);
        } else {
            relations.put(citizen, value);
        }
        return value;
    }

    /** Tick de jogo do último presente deste jogador, ou {@code Long.MIN_VALUE} se nunca recebeu. */
    public long lastGiftFrom(UUID player) {
        return lastGifts.getOrDefault(player, Long.MIN_VALUE);
    }

    public void setLastGift(UUID player, long gameTime) {
        lastGifts.put(player, gameTime);
    }
}
