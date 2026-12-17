package net.villagercivilization.event;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.citizen.VitalState;
import net.villagercivilization.network.CitizenSheetPayload;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.reputation.ReputationAction;
import net.villagercivilization.reputation.ReputationService;
import org.jspecify.annotations.Nullable;

/** Liga o mundo físico ao registro: quem aparece ganha identidade, e o que o jogador faz tem consequência. */
public final class CitizenEvents {

    private CitizenEvents() {
    }

    public static void register() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof LivingEntity living && Citizens.isCitizen(living)) {
                Citizens.resolve(level, living);
            }
        });

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (damageTaken > 0 && entity.isAlive() && Citizens.isCitizen(entity) && source.getEntity() instanceof ServerPlayer player) {
                ReputationService.apply(player, ReputationAction.ATTACK_VILLAGER, entity, entity);
            }
        });

        ServerLivingEntityEvents.AFTER_DEATH.register(CitizenEvents::afterDeath);

        UseEntityCallback.EVENT.register(CitizenEvents::interact);
    }

    private static void afterDeath(LivingEntity entity, DamageSource source) {
        if (!(entity.level() instanceof ServerLevel level)) {
            return;
        }
        ServerPlayer killer = source.getEntity() instanceof ServerPlayer player ? player : null;

        if (Citizens.isCitizen(entity)) {
            CitizenProfile profile = Citizens.resolve(level, entity);
            profile.setState(VitalState.DEAD);
            CitizenRegistry.get(level.getServer()).setDirty();
            if (killer != null) {
                // O morto não guarda rancor; quem viu, guarda.
                ReputationService.apply(killer, ReputationAction.KILL_VILLAGER, null, entity);
            }
        } else if (killer != null && entity.getType() == EntityTypes.IRON_GOLEM) {
            ReputationService.apply(killer, ReputationAction.KILL_GOLEM, null, entity);
        }
    }

    /**
     * Agachado e de mão vazia: abre a ficha do cidadão. De outro jeito, o clique segue para o
     * comércio vanilla, a não ser que o cidadão seja hostil ao jogador: aí ele se recusa.
     */
    private static InteractionResult interact(Player user, Level world, InteractionHand hand, Entity target, @Nullable EntityHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !Citizens.isCitizen(target)
                || !(world instanceof ServerLevel level) || !(user instanceof ServerPlayer player) || player.isSpectator()) {
            return InteractionResult.PASS;
        }
        CitizenProfile profile = Citizens.resolve(level, (LivingEntity) target);

        if (player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty()) {
            if (ServerPlayNetworking.canSend(player, CitizenSheetPayload.TYPE)) {
                ServerPlayNetworking.send(player, CitizenSheetPayload.of(profile, player.getUUID(), level.getGameTime()));
            }
            return InteractionResult.SUCCESS;
        }

        if (profile.levelOf(player.getUUID()).refusesTrade()) {
            player.sendOverlayMessage(Component.translatable("villagercivilization.message.refuses_trade", profile.firstName()));
            return InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }
}
