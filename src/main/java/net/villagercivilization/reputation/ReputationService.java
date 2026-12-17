package net.villagercivilization.reputation;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.persistence.CitizenRegistry;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Aplica as consequências de uma ação do jogador: o cidadão envolvido sente a variação cheia
 * e quem presenciou sente a metade. Sem testemunha, ninguém fica sabendo (seção 04).
 */
public final class ReputationService {

    /** Alcance, em blocos, em que um cidadão consegue presenciar um acontecimento. */
    public static final double WITNESS_RANGE = 16.0;

    private ReputationService() {
    }

    /**
     * @param subject o cidadão diretamente envolvido, ou nulo se a vítima não é cidadã (um golem, por exemplo)
     * @param where   a entidade no centro do acontecimento, de onde se procuram as testemunhas
     * @return quantos cidadãos mudaram de opinião
     */
    public static int apply(ServerPlayer player, ReputationAction action, @Nullable LivingEntity subject, LivingEntity where) {
        ServerLevel level = player.level();
        int affected = 0;

        if (subject != null && Citizens.isCitizen(subject)) {
            Citizens.resolve(level, subject).addReputation(player.getUUID(), action.delta());
            affected++;
        }

        List<LivingEntity> witnesses = level.getEntitiesOfClass(LivingEntity.class,
                where.getBoundingBox().inflate(WITNESS_RANGE),
                other -> other != subject && other.isAlive() && Citizens.isCitizen(other) && other.hasLineOfSight(player));
        for (LivingEntity witness : witnesses) {
            CitizenProfile profile = Citizens.resolve(level, witness);
            profile.addReputation(player.getUUID(), action.witnessDelta());
            affected++;
        }

        if (affected > 0) {
            CitizenRegistry.get(level.getServer()).setDirty();
        }
        return affected;
    }
}
