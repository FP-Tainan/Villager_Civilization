package net.villagercivilization.event;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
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
import net.villagercivilization.housing.Housing;
import net.villagercivilization.housing.Invitations;
import net.villagercivilization.network.CitizenSheetPayload;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.reputation.ReputationAction;
import net.villagercivilization.reputation.ReputationService;
import net.villagercivilization.request.Requests;
import net.villagercivilization.settlement.Villages;
import net.villagercivilization.social.Conversations;
import net.villagercivilization.social.Gifts;
import org.jspecify.annotations.Nullable;

/** Liga o mundo físico ao registro: quem aparece ganha identidade, e o que o jogador faz tem consequência. */
public final class CitizenEvents {

    private CitizenEvents() {
    }

    public static void register() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof LivingEntity living && Citizens.isCitizen(living)) {
                Citizens.resolve(level, living);
                Conversations.track(level, living);
            }
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof LivingEntity living) {
                Conversations.untrack(level, living);
            }
        });
        ServerTickEvents.END_LEVEL_TICK.register(Conversations::tick);
        ServerTickEvents.END_LEVEL_TICK.register(Housing::tick);
        ServerTickEvents.END_LEVEL_TICK.register(Villages::tick);
        ServerTickEvents.END_LEVEL_TICK.register(net.villagercivilization.social.Dialogue::tick);
        ServerTickEvents.END_LEVEL_TICK.register(Requests::tick);
        ServerTickEvents.END_LEVEL_TICK.register(net.villagercivilization.intrigue.Intrigues::tick);
        ServerTickEvents.END_LEVEL_TICK.register(net.villagercivilization.economy.Economy::tick);
        ServerTickEvents.END_LEVEL_TICK.register(net.villagercivilization.migration.Migration::tick);
        ServerTickEvents.END_LEVEL_TICK.register(net.villagercivilization.trade.Trade::tick);
        ServerTickEvents.END_LEVEL_TICK.register(net.villagercivilization.road.Roads::tick);
        ServerTickEvents.END_LEVEL_TICK.register(net.villagercivilization.road.Bandits::tick);
        ServerTickEvents.END_SERVER_TICK.register(Villages::tickPlayers);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            Conversations.clear();
            net.villagercivilization.social.Dialogue.clear();
            Villages.clear();
        });

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (damageTaken > 0 && entity.isAlive() && Citizens.isCitizen(entity) && source.getEntity() instanceof ServerPlayer player) {
                ReputationService.apply(player, ReputationAction.ATTACK_VILLAGER, entity, entity);
            }
        });

        ServerLivingEntityEvents.AFTER_DEATH.register(CitizenEvents::afterDeath);

        UseEntityCallback.EVENT.register(CitizenEvents::interact);
        // A escritura usada numa cama lavra a escritura da casa (e não deita o jogador).
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((user, world, hand, hit) -> {
            net.minecraft.world.level.block.state.BlockState state = world.getBlockState(hit.getBlockPos());
            if (!Invitations.isInvitation(user.getItemInHand(hand)) || !(state.getBlock() instanceof net.minecraft.world.level.block.BedBlock)) {
                return InteractionResult.PASS;
            }
            if (world instanceof ServerLevel level && user instanceof ServerPlayer player) {
                Invitations.useOnBed(player, level, hit.getBlockPos(), state, user.getItemInHand(hand));
            }
            return InteractionResult.SUCCESS;
        });
    }

    private static void afterDeath(LivingEntity entity, DamageSource source) {
        if (!(entity.level() instanceof ServerLevel level)) {
            return;
        }
        ServerPlayer killer = source.getEntity() instanceof ServerPlayer player ? player : null;
        if (killer != null) {
            Requests.onKill(killer, entity);
            net.villagercivilization.intrigue.Intrigues.onKill(killer, entity);
        }

        if (Citizens.isCitizen(entity)) {
            CitizenProfile profile = Citizens.resolve(level, entity);
            profile.setState(VitalState.DEAD);
            net.villagercivilization.intrigue.Intrigues.death(CitizenRegistry.get(level.getServer()), profile, level.getGameTime());
            // O morto deixa a cama; a família continua anotada, porque a história dele ainda conta.
            Housing.moveOut(CitizenRegistry.get(level.getServer()), profile);
            CitizenRegistry.get(level.getServer()).setDirty();
            if (killer != null) {
                // O morto não guarda rancor; quem viu, guarda.
                ReputationService.apply(killer, ReputationAction.KILL_VILLAGER, entity, entity);
            }
        } else if (killer != null && entity.getType() == EntityTypes.IRON_GOLEM) {
            ReputationService.apply(killer, ReputationAction.KILL_GOLEM, null, entity);
        }
    }

    /**
     * Agachado e de mão vazia: abre a ficha do cidadão. Agachado com comida: dá um presente. De outro jeito, o clique segue para o
     * comércio vanilla, a não ser que o cidadão seja hostil ao jogador: aí ele se recusa.
     */
    private static InteractionResult interact(Player user, Level world, InteractionHand hand, Entity target, @Nullable EntityHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !Citizens.isCitizen(target)
                || !(world instanceof ServerLevel level) || !(user instanceof ServerPlayer player) || player.isSpectator()) {
            return InteractionResult.PASS;
        }
        CitizenProfile profile = Citizens.resolve(level, (LivingEntity) target);

        // A ficha e a conversa abrem pela tecla do mod (V), não pelo clique: ver Dialogue.handle.

        // Com um Convite de Residência na mão: o convite para morar.
        if (Invitations.isInvitation(player.getItemInHand(hand))) {
            Invitations.use(player, level, (LivingEntity) target, player.getItemInHand(hand));
            return InteractionResult.SUCCESS;
        }

        // Agachado com comida na mão: um presente. Aceito ou não, o clique não abre o comércio.
        if (player.isShiftKeyDown() && Gifts.isGift(player.getItemInHand(hand), profile)) {
            return Gifts.give(player, level, (LivingEntity) target, profile, player.getItemInHand(hand))
                    ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }

        if (profile.levelOf(player.getUUID()).refusesTrade()) {
            player.sendOverlayMessage(Component.translatable("villagercivilization.message.refuses_trade", profile.firstName()));
            return InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }
}
