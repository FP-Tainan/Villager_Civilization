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
import net.villagercivilization.network.RequestActionPayload;
import net.villagercivilization.network.RequestBoardPayload;
import net.villagercivilization.network.VillageSheetPayload;
import net.villagercivilization.village.VillageContent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Villager Civilization: aldeões como cidadãos persistentes e vilas como sociedades.
 * Versão 0.1 do roadmap: identidade, ficha, persistência e reputação básica.
 */
public final class VillagerCivilization implements ModInitializer {

    public static final String MODID = "villagercivilization";
    public static final Logger LOGGER = LoggerFactory.getLogger("Villager Civilization");

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }

    @Override
    public void onInitialize() {
        Citizens.init();
        VillageContent.init();
        PayloadTypeRegistry.clientboundPlay().register(CitizenSheetPayload.TYPE, CitizenSheetPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HouseSheetPayload.TYPE, HouseSheetPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VillageSheetPayload.TYPE, VillageSheetPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(RequestBoardPayload.TYPE, RequestBoardPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestActionPayload.TYPE, RequestActionPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(RequestActionPayload.TYPE,
                (payload, context) -> RequestActionPayload.handle(payload, context.player()));
        CitizenEvents.register();
        CivilizationCommand.register();
    }
}
