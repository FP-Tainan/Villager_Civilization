package net.villagercivilization.reputation;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.memory.EventRecord;
import net.villagercivilization.memory.Memory;
import net.villagercivilization.memory.MemorySource;
import net.villagercivilization.persistence.CitizenRegistry;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Registra o que o jogador fez e aplica as consequências (seção 04): o cidadão envolvido sente a
 * variação cheia, quem presenciou sente a metade, e todos eles passam a <b>lembrar</b> do
 * acontecimento. Sem testemunha e sem vítima cidadã, nada é registrado: ninguém fica sabendo.
 * Quem não viu só vai saber se alguém contar ({@code Conversations}).
 */
public final class ReputationService {

    /** Alcance, em blocos, em que um cidadão consegue presenciar um acontecimento. */
    public static final double WITNESS_RANGE = 16.0;

    /** Golpes seguidos na mesma vítima dentro deste tempo (10 segundos) são a mesma agressão. */
    public static final long SAME_EVENT_TICKS = 200;

    private ReputationService() {
    }

    /**
     * @param subject o cidadão diretamente envolvido (pode já estar morto), ou nulo se a vítima não é cidadã (um golem, por exemplo)
     * @param where   a entidade no centro do acontecimento, de onde se procuram as testemunhas
     * @return quantos cidadãos ficaram sabendo agora
     */
    public static int apply(ServerPlayer player, ReputationAction action, @Nullable LivingEntity subject, LivingEntity where) {
        ServerLevel level = player.level();
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        long now = level.getGameTime();

        CitizenProfile involved = subject != null && Citizens.isCitizen(subject) ? Citizens.resolve(level, subject) : null;
        List<CitizenProfile> witnesses = new ArrayList<>();
        // Um presente é assunto de quem dá e de quem recebe; só crime tem testemunha.
        if (action.isCrime()) {
            for (LivingEntity witness : level.getEntitiesOfClass(LivingEntity.class,
                    where.getBoundingBox().inflate(WITNESS_RANGE),
                    other -> other != subject && other != where && other.isAlive() && Citizens.isCitizen(other) && other.hasLineOfSight(player))) {
                witnesses.add(Citizens.resolve(level, witness));
            }
        }
        // A vítima que morreu entra no registro do acontecimento, mas não lembra de nada.
        boolean remembers = involved != null && subject.isAlive();
        if (!remembers && witnesses.isEmpty()) {
            return 0;
        }

        Optional<UUID> victim = Optional.ofNullable(involved).map(CitizenProfile::id);
        EventRecord event = registry.findOngoing(action, player.getUUID(), victim, now - SAME_EVENT_TICKS).orElse(null);
        if (event == null) {
            event = new EventRecord(UUID.randomUUID(), action, player.getUUID(), victim,
                    level.dimension().identifier().toString(), where.blockPosition().asLong(), now,
                    witnesses.stream().map(CitizenProfile::id).toList());
            registry.addEvent(event);
        }

        int learned = 0;
        if (remembers && learn(involved, event, MemorySource.INVOLVED, null, now)) {
            learned++;
        }
        for (CitizenProfile witness : witnesses) {
            if (learn(witness, event, MemorySource.WITNESS, null, now)) {
                learned++;
            }
        }
        if (learned > 0) {
            registry.setDirty();
        }
        return learned;
    }

    /**
     * O cidadão fica sabendo de um acontecimento e muda de opinião sobre o autor conforme a fonte.
     * Quem já sabia não muda de opinião outra vez. Devolve se aprendeu algo novo.
     */
    public static boolean learn(CitizenProfile citizen, EventRecord event, MemorySource source, @Nullable UUID toldBy, long now) {
        if (!citizen.social().remember(new Memory(event.id(), source, Optional.ofNullable(toldBy), now))) {
            return false;
        }
        int delta = switch (source) {
            case INVOLVED -> event.action().delta();
            case WITNESS -> event.action().witnessDelta();
            case HEARSAY -> event.action().hearsayDelta();
        };
        citizen.addReputation(event.author(), delta);
        return true;
    }
}
