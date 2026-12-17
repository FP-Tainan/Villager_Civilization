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
