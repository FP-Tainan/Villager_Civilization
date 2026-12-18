package net.villagercivilization.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.villagercivilization.village.VillageContent;
import net.villagercivilization.village.VillageGuardEntity;
import net.villagercivilization.network.CitizenSheetPayload;
import net.villagercivilization.network.HouseSheetPayload;
import net.villagercivilization.network.RequestBoardPayload;
import net.villagercivilization.network.VillageSheetPayload;

public final class VillagerCivilizationClient implements ClientModInitializer {

    /** A tecla que abre a ficha do cidadão para quem o jogador olha (V, de villager). Fecha a ficha também. */
    public static final net.minecraft.client.KeyMapping SHEET_KEY = new net.minecraft.client.KeyMapping(
            "key.villagercivilization.sheet", com.mojang.blaze3d.platform.InputConstants.KEY_V, net.minecraft.client.KeyMapping.Category.GAMEPLAY);

    /** A ficha abre de mais longe que o clique: não é preciso encostar no aldeão. */
    private static final double SHEET_REACH = 6.0;

    private static void openSheet(Minecraft client) {
        if (client.player == null || client.level == null) {
            return;
        }
        net.minecraft.world.entity.Entity target = client.crosshairPickEntity;
        if (target == null) {
            net.minecraft.world.phys.Vec3 eye = client.player.getEyePosition();
            net.minecraft.world.phys.Vec3 reach = client.player.getViewVector(1.0f).scale(SHEET_REACH);
            net.minecraft.world.phys.EntityHitResult hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(
                    client.player, eye, eye.add(reach), client.player.getBoundingBox().expandTowards(reach).inflate(1.0),
                    entity -> entity instanceof net.minecraft.world.entity.LivingEntity && !entity.isSpectator(), SHEET_REACH * SHEET_REACH);
            target = hit == null ? null : hit.getEntity();
        }
        if (target == null) {
            client.player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("villagercivilization.message.look_at_citizen"));
            return;
        }
        // Se é cidadão quem decide é o servidor: outro mod pode ter posto o aldeão dele na lista.
        ClientPlayNetworking.send(new net.villagercivilization.network.CitizenActionPayload(target.getId(), net.villagercivilization.social.Dialogue.SHEET));
    }

    @Override
    public void onInitializeClient() {
        ModelLayerRegistry.registerModelLayer(VillageGuardRenderer.LAYER, VillageGuardRenderer::createLayer);
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, VillageContent.VILLAGE_GUARD,
                (EntityRendererProvider<VillageGuardEntity>) VillageGuardRenderer.Guard::new);

        ClientPlayNetworking.registerGlobalReceiver(CitizenSheetPayload.TYPE, (payload, context) ->
                Minecraft.getInstance().setScreenAndShow(new CitizenSheetScreen(payload)));
        ClientPlayNetworking.registerGlobalReceiver(HouseSheetPayload.TYPE, (payload, context) ->
                Minecraft.getInstance().setScreenAndShow(new HouseSheetScreen(payload)));
        ClientPlayNetworking.registerGlobalReceiver(VillageSheetPayload.TYPE, (payload, context) ->
                Minecraft.getInstance().setScreenAndShow(new VillageSheetScreen(payload)));
        ClientPlayNetworking.registerGlobalReceiver(net.villagercivilization.network.TerritoryMapPayload.TYPE, (payload, context) ->
                Minecraft.getInstance().setScreenAndShow(new TerritoryMapScreen(payload)));
        net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(SHEET_KEY);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (SHEET_KEY.consumeClick()) {
                openSheet(client);
            }
        });
        // A fala chega de novo a cada pergunta: se a conversa com ele já está aberta, só troca o texto.
        ClientPlayNetworking.registerGlobalReceiver(net.villagercivilization.network.DialoguePayload.TYPE, (payload, context) -> {
            Minecraft client = Minecraft.getInstance();
            if (payload.node().isEmpty()) {
                // A conversa acabou: fecha a tela dela, se ainda é ela que está aberta.
                if (client.gui.screen() instanceof TalkScreen) {
                    client.setScreenAndShow(null);
                }
            } else if (client.gui.screen() instanceof TalkScreen open && open.entityId() == payload.entityId()) {
                open.update(payload);
            } else {
                client.setScreenAndShow(new TalkScreen(payload));
            }
        });
        // O quadro chega de novo depois de cada ação: se já está aberto, só troca o conteúdo.
        ClientPlayNetworking.registerGlobalReceiver(RequestBoardPayload.TYPE, (payload, context) -> {
            Minecraft client = Minecraft.getInstance();
            if (client.gui.screen() instanceof RequestBoardScreen open) {
                open.update(payload);
            } else {
                client.setScreenAndShow(new RequestBoardScreen(payload));
            }
        });
    }
}
