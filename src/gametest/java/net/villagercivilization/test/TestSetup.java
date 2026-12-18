package net.villagercivilization.test;

import net.fabricmc.api.ModInitializer;
import net.villagercivilization.settlement.Villages;

/**
 * Prepara o mod para os testes no mundo. Os cenários dividem o mesmo mundo, então as vilas não
 * são reconhecidas sozinhas: cada teste chama o que quer provar e desfaz a vila que criou.
 */
public class TestSetup implements ModInitializer {

    @Override
    public void onInitialize() {
        Villages.automatic = false;
        net.villagercivilization.request.Requests.housingRequests = false;
    }
}
