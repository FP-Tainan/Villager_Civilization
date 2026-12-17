package net.villagercivilization.social;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.family.Families;
import net.villagercivilization.memory.EventRecord;
import net.villagercivilization.memory.Memory;
import net.villagercivilization.memory.MemorySource;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.reputation.ReputationService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * As conversas entre cidadãos (seção 04): quem está perto conversa de vez em quando, a amizade
 * entre os dois cresce e um crime que um deles conhece passa para o outro, como boato. É por
 * aqui que a notícia chega, com atraso, a quem não estava lá.
 *
 * <p>O custo é limitado: uma rodada a cada {@link #INTERVAL} ticks por dimensão e no máximo
 * {@link #MAX_PER_ROUND} conversas por rodada (seção 11).
 */
public final class Conversations {

    /** De quanto em quanto tempo há uma rodada de conversas: 5 segundos. */
    public static final int INTERVAL = 100;
    public static final int MAX_PER_ROUND = 16;
    /** Distância, em blocos, para dois cidadãos conversarem. */
    public static final double RANGE = 5.0;
    /** Quem tem a amizade abaixo disto com quem conta não acredita no boato. */
    public static final int DISTRUST = -25;

    /** Os cidadãos com corpo carregado, por dimensão. As referências são fracas: quem some do mundo sai sozinho. */
    private static final Map<ServerLevel, Set<LivingEntity>> LOADED = new WeakHashMap<>();

    private Conversations() {
    }

    public static void track(ServerLevel level, LivingEntity citizen) {
        LOADED.computeIfAbsent(level, key -> Collections.newSetFromMap(new WeakHashMap<>())).add(citizen);
    }

    public static void untrack(ServerLevel level, LivingEntity citizen) {
        Set<LivingEntity> loaded = LOADED.get(level);
        if (loaded != null) {
            loaded.remove(citizen);
        }
    }

    /** Os cidadãos com corpo carregado nesta dimensão, agora. */
    public static List<LivingEntity> loaded(ServerLevel level) {
        Set<LivingEntity> loaded = LOADED.get(level);
        return loaded == null ? List.of() : new ArrayList<>(loaded);
    }

    public static void clear() {
        LOADED.clear();
    }

    public static void tick(ServerLevel level) {
        if (level.getGameTime() % INTERVAL != 0) {
            return;
        }
        Set<LivingEntity> loaded = LOADED.get(level);
        if (loaded == null || loaded.size() < 2) {
            return;
        }
        List<LivingEntity> order = new ArrayList<>(loaded);
        Collections.shuffle(order, new java.util.Random(level.getRandom().nextLong()));

        int talks = 0;
        for (LivingEntity speaker : order) {
            if (talks >= MAX_PER_ROUND) {
                break;
            }
            if (!speaker.isAlive() || speaker.isSleeping() || speaker instanceof Mob mob && mob.isNoAi()) {
                continue;
            }
            // Quem é mais sociável puxa conversa mais vezes: de 10% a 60% de chance por rodada.
            CitizenProfile profile = Citizens.resolve(level, speaker);
            if (level.getRandom().nextInt(100) >= 10 + profile.personality().sociability() / 2) {
                continue;
            }
            LivingEntity listener = level.getNearestEntity(LivingEntity.class, TargetingConditions.forNonCombat()
                            .range(RANGE).selector((other, where) -> other != speaker && Citizens.isCitizen(other) && !other.isSleeping()),
                    speaker, speaker.getX(), speaker.getY(), speaker.getZ(), speaker.getBoundingBox().inflate(RANGE));
            if (listener != null) {
                converse(level, speaker, listener);
                talks++;
            }
        }
    }

    /**
     * Uma conversa: os dois ficam um pouco mais amigos e quem puxou a conversa conta ao outro o
     * crime mais recente que o outro ainda não conhece. Devolve se algum boato passou.
     */
    public static boolean converse(ServerLevel level, LivingEntity speakerEntity, LivingEntity listenerEntity) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        CitizenProfile speaker = Citizens.resolve(level, speakerEntity);
        CitizenProfile listener = Citizens.resolve(level, listenerEntity);

        speaker.social().addRelation(listener.id(), 1);
        listener.social().addRelation(speaker.id(), 1);
        registry.setDirty();
        // Amizade que cresce o bastante entre dois adultos solteiros vira casamento.
        Families.tryMarry(level, speaker, listener);

        if (listener.social().relationOf(speaker.id()) < DISTRUST) {
            return false;
        }
        List<Memory> memories = speaker.social().memories();
        for (int n = memories.size() - 1; n >= 0; n--) {
            Memory memory = memories.get(n);
            if (listener.social().knows(memory.event())) {
                continue;
            }
            EventRecord event = registry.findEvent(memory.event()).orElse(null);
            // Só crime vira boato, e ninguém conta ao outro o que foi feito com o próprio outro.
            if (event == null || !event.action().isCrime() || event.victim().filter(listener.id()::equals).isPresent()) {
                continue;
            }
            return ReputationService.learn(listener, event, MemorySource.HEARSAY, speaker.id(), level.getGameTime());
        }
        return false;
    }
}
