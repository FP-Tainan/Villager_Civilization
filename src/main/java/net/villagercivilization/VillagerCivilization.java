package net.villagercivilization;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.command.CivilizationCommand;
import net.villagercivilization.event.CitizenEvents;
import net.villagercivilization.network.CitizenSheetPayload;
import net.villagercivilization.network.HouseSheetPayload;
import net.villagercivilization.network.MapRequestPayload;
import net.villagercivilization.network.RequestActionPayload;
import net.villagercivilization.network.RequestBoardPayload;
import net.villagercivilization.network.TerritoryMapPayload;
import net.villagercivilization.network.VillageSheetPayload;
import net.villagercivilization.village.VillageContent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Villager Civilization: aldeões como cidadãos persistentes e vilas como sociedades.
 * O servidor é a autoridade: o cliente só pede e mostra.
 */
public final class VillagerCivilization implements ModInitializer {

    public static final String MODID = "villagercivilization";
    public static final Logger LOGGER = LoggerFactory.getLogger("Villager Civilization");

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }

    @Override
    public void onInitialize() {
        Config.load();
        Citizens.init();
        VillageContent.init();
        // Os itens dos outros mods só estão todos registrados quando o servidor sobe.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(server -> net.villagercivilization.economy.Foods.init());
        PayloadTypeRegistry.clientboundPlay().register(CitizenSheetPayload.TYPE, CitizenSheetPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HouseSheetPayload.TYPE, HouseSheetPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VillageSheetPayload.TYPE, VillageSheetPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(RequestBoardPayload.TYPE, RequestBoardPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TerritoryMapPayload.TYPE, TerritoryMapPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestActionPayload.TYPE, RequestActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MapRequestPayload.TYPE, MapRequestPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(net.villagercivilization.network.DialoguePayload.TYPE, net.villagercivilization.network.DialoguePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(net.villagercivilization.network.CitizenActionPayload.TYPE, net.villagercivilization.network.CitizenActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(net.villagercivilization.network.DialogueChoicePayload.TYPE, net.villagercivilization.network.DialogueChoicePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(net.villagercivilization.network.DialogueChoicePayload.TYPE,
                (payload, context) -> net.villagercivilization.social.Dialogue.handle(context.player(), payload));
        // O livro de diálogos vem dos pacotes de dados: lido ao abrir o mundo e a cada /reload.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(
                server -> net.villagercivilization.social.Dialogue.load(server.getResourceManager()));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.END_DATA_PACK_RELOAD.register(
                (server, resources, success) -> net.villagercivilization.social.Dialogue.load(server.getResourceManager()));
        ServerPlayNetworking.registerGlobalReceiver(net.villagercivilization.network.CitizenActionPayload.TYPE,
                (payload, context) -> net.villagercivilization.social.Dialogue.handle(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(MapRequestPayload.TYPE, (payload, context) -> TerritoryMapPayload.send(context.player()));
        ServerPlayNetworking.registerGlobalReceiver(RequestActionPayload.TYPE,
                (payload, context) -> RequestActionPayload.handle(payload, context.player()));
        CitizenEvents.register();
        CivilizationCommand.register();
    }
}
