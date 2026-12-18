package net.villagercivilization.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.intrigue.Intrigue;
import net.villagercivilization.intrigue.Intrigues;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.social.Dialogue;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** As intrigas da vila: o palerma que furta, a conversa que o faz parar por uns dias, e a peça roubada do ferreiro. */
public class IntrigueGameTest {

    private static Set<String> flags(KingdomGameTest.World world, VillageData village, CitizenProfile profile, ServerPlayer player, long now) {
        Set<String> state = new HashSet<>();
        Intrigues.flags(world.registry, village, profile, player, now, state);
        return state;
    }

    @GameTest
    public void theNitwitStealsUntilTalkedOutOfIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        UUID who = player.getUUID();
        long now = level.getGameTime();
        try (KingdomGameTest.World world = new KingdomGameTest.World(helper)) {
            VillageData home = world.village("Furto", 0, Optional.empty());
            CitizenProfile farmer = world.citizen(home, "minecraft:farmer");
            helper.assertTrue(Intrigues.thief(world.registry, home, now).isEmpty(), "sem palerma não há ladrão");
            Intrigues.simulate(world.registry, home, level.getRandom(), now);
            helper.assertValueEqual(Intrigues.of(world.registry, home).thefts(), 0, "vila sem palerma não tem furto");

            CitizenProfile nitwit = world.citizen(home, Intrigues.NITWIT);
            int food = home.stock().food();
            Intrigues.simulate(world.registry, home, level.getRandom(), now);
            Intrigue intrigue = Intrigues.of(world.registry, home);
            helper.assertValueEqual(intrigue.thefts(), 1, "o primeiro furto");
            helper.assertValueEqual(home.stock().food(), food - Intrigues.LOOT_FOOD, "a comida que sumiu da despensa");
            Intrigues.simulate(world.registry, home, level.getRandom(), now + 100);
            helper.assertValueEqual(intrigue.thefts(), 1, "um furto por dia");
            helper.assertTrue(flags(world, home, farmer, player, now).contains("thefts"), "os vizinhos comentam o furto");
            helper.assertTrue(flags(world, home, nitwit, player, now).contains("thief_fresh"), "o palerma é o ladrão");

            // Conselho de desconhecido não pega; de quem ele gosta, pega, e a vila fica grata.
            Intrigues.act(player, level, nitwit, "reform:persuade");
            helper.assertTrue(intrigue.quietUntil() == 0, "o palerma não ouve um desconhecido");
            nitwit.setReputation(who, Intrigues.PERSUADE_OPINION);
            Intrigues.act(player, level, nitwit, "reform:persuade");
            helper.assertTrue(intrigue.quietUntil() >= now + Intrigues.QUIET_DAYS * Intrigues.DAY, "o palerma promete parar");
            helper.assertValueEqual(farmer.reputationOf(who), Intrigues.GRATITUDE, "a gratidão da vila");
            helper.assertTrue(flags(world, home, nitwit, player, now).contains("thief_quiet"), "o palerma cumpre a promessa");
            helper.assertTrue(flags(world, home, farmer, player, now).contains("quieted_by_player"), "os vizinhos sabem quem resolveu");
            Intrigues.simulate(world.registry, home, level.getRandom(), now + Intrigues.DAY * 2);
            helper.assertValueEqual(intrigue.thefts(), 1, "quieto, ele não furta");

            // Casamento e morte viram assunto dos vizinhos, não dos envolvidos.
            CitizenProfile bride = world.citizen(home, "minecraft:farmer");
            Intrigues.wedding(world.registry, farmer, bride, now);
            helper.assertTrue(flags(world, home, nitwit, player, now).contains("wedding"), "o casamento é assunto na vila");
            helper.assertTrue(!flags(world, home, bride, player, now).contains("wedding"), "quem casou não fofoca o próprio casamento");
            helper.assertValueEqual(Intrigues.names(world.registry, home, nitwit, now)[5], farmer.firstName(), "quem casou");
            Intrigues.death(world.registry, bride, now);
            helper.assertTrue(flags(world, home, farmer, player, now).contains("death"), "a morte é assunto na vila");
            helper.assertTrue(!flags(world, home, farmer, player, now + Intrigues.RECENT + 1).contains("death"), "e deixa de ser com o tempo");

            // Passado o prazo, ele volta a furtar.
            long later = intrigue.quietUntil() + 1;
            Intrigues.simulate(world.registry, home, level.getRandom(), later);
            helper.assertValueEqual(intrigue.thefts(), 2, "ele volta a furtar");
            helper.assertTrue(flags(world, home, nitwit, player, later).contains("thief_relapsed"), "o palerma recaiu");
        }
        player.discard();
        helper.succeed();
    }

    @GameTest
    public void theStolenPieceComesHome(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        UUID who = player.getUUID();
        long now = level.getGameTime();
        try (KingdomGameTest.World world = new KingdomGameTest.World(helper)) {
            VillageData home = world.village("Forja", 0, Optional.empty());
            VillageData far = world.village("Feira", 400, Optional.empty());
            world.citizen(home, Intrigues.NITWIT);
            helper.assertTrue(!Intrigues.startHeist(world.registry, home, level.getRandom(), now, true), "sem ferreiro não há o que roubar");
            CitizenProfile smith = world.citizen(home, "minecraft:weaponsmith");
            helper.assertTrue(!Intrigues.startHeist(world.registry, home, level.getRandom(), now, false), "sem vila vizinha não há a quem vender");
            home.learn(far.id());
            CitizenProfile buyer = world.citizen(far, "minecraft:farmer");

            helper.assertTrue(Intrigues.startHeist(world.registry, home, level.getRandom(), now, false), "a peça some");
            Intrigue.Heist heist = Intrigues.of(world.registry, home).heist().orElseThrow();
            helper.assertValueEqual(heist.holder().orElseThrow(), buyer.id(), "quem comprou a peça");
            helper.assertTrue(Dialogue.facts(player, level, smith).village().contains("heist_owner_sold"), "o ferreiro pede ajuda");
            helper.assertTrue(Dialogue.facts(player, level, buyer).village().contains("heist_holder"), "o comprador mostra a compra");

            // Sem esmeraldas o comprador não vende; a quem ele estima, devolve de graça.
            Intrigues.act(player, level, buyer, "heist:buy");
            helper.assertTrue(!Dialogue.facts(player, level, smith).village().contains("has_loot"), "a peça continua com o comprador");
            buyer.setReputation(who, Intrigues.PLEAD_OPINION);
            Intrigues.act(player, level, buyer, "heist:plead");
            ItemStack loot = ItemStack.EMPTY;
            for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                if (Intrigues.isLoot(player.getInventory().getItem(slot), heist)) {
                    loot = player.getInventory().getItem(slot);
                }
            }
            helper.assertTrue(loot.is(Items.IRON_SWORD) && loot.isEnchanted(), "a espada encantada do ferreiro");
            helper.assertTrue(!Dialogue.facts(player, level, buyer).village().contains("heist_holder"), "o comprador já não tem a peça");
            helper.assertTrue(Dialogue.facts(player, level, smith).village().contains("has_loot"), "o ferreiro vê a peça com o jogador");

            Intrigues.act(player, level, smith, "heist:return");
            helper.assertTrue(Intrigues.of(world.registry, home).heist().isEmpty(), "a história acaba com a devolução");
            helper.assertValueEqual(player.getInventory().countItem(Items.IRON_SWORD), 0, "a espada volta ao ferreiro");
            helper.assertValueEqual(player.getInventory().countItem(Items.EMERALD), Intrigues.REWARD, "a recompensa");
            helper.assertTrue(smith.reputationOf(who) > 0, "a gratidão do ferreiro");
            helper.assertTrue(Dialogue.facts(player, level, smith).remembers().contains("victim:complete_quest"), "o ferreiro lembra do favor");

            // Pelos saqueadores: enquanto a peça está com o bando, ele continua na estrada.
            helper.assertTrue(Intrigues.startHeist(world.registry, home, level.getRandom(), now, true), "os saqueadores levam outra");
            helper.assertTrue(Intrigues.banditsHold(world.registry, home), "o bando está com a peça");
            helper.assertTrue(Dialogue.facts(player, level, smith).village().contains("heist_owner_bandits"), "o ferreiro culpa os saqueadores");
            Intrigues.simulate(world.registry, home, level.getRandom(), now + Intrigues.HEIST_LIFETIME + Intrigues.DAY);
            helper.assertTrue(Intrigues.of(world.registry, home).heist().isEmpty(), "ninguém indo atrás, a peça some de vez");
        }
        player.discard();
        helper.succeed();
    }
}
