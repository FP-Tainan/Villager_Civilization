package net.villagercivilization.social;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.reputation.ReputationAction;
import net.villagercivilization.reputation.ReputationService;

/**
 * Presentes de comida: o caminho da reparação (seção 04). Agachado, com uma comida na mão,
 * clique num cidadão para dar uma unidade. Uma das comidas preferidas dele vale +5; qualquer
 * outra, +2. Cada cidadão aceita um presente por dia de jogo de cada jogador.
 */
public final class Gifts {

    /** Intervalo entre presentes do mesmo jogador ao mesmo cidadão: um dia de jogo. */
    public static final long COOLDOWN = 24000;

    private Gifts() {
    }

    /** Serve de presente o que é comida e também o que o cidadão tem por comida preferida (o bolo é um bloco, não uma comida). */
    public static boolean isGift(ItemStack stack, CitizenProfile profile) {
        return !stack.isEmpty() && (stack.has(DataComponents.FOOD) || isFavorite(stack, profile));
    }

    private static boolean isFavorite(ItemStack stack, CitizenProfile profile) {
        return profile.favoriteFoods().contains(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    }

    /** Entrega o presente. Devolve se o cidadão aceitou (e a comida foi consumida). */
    public static boolean give(ServerPlayer player, ServerLevel level, LivingEntity target, CitizenProfile profile, ItemStack stack) {
        long now = level.getGameTime();
        long last = profile.social().lastGiftFrom(player.getUUID());
        if (last != Long.MIN_VALUE && now - last < COOLDOWN) {
            player.sendOverlayMessage(Component.translatable("villagercivilization.message.gift_too_soon", profile.firstName()));
            return false;
        }

        boolean favorite = isFavorite(stack, profile);
        profile.social().setLastGift(player.getUUID(), now);
        ReputationService.apply(player, favorite ? ReputationAction.DELIVER_FOOD : ReputationAction.GIVE_FOOD, target, target);
        CitizenRegistry.get(level.getServer()).setDirty();

        stack.consume(1, player);
        level.broadcastEntityEvent(target, EntityEvent.VILLAGER_HAPPY);
        player.sendOverlayMessage(Component.translatable(
                favorite ? "villagercivilization.message.gift_favorite" : "villagercivilization.message.gift_accepted", profile.firstName()));
        return true;
    }
}
