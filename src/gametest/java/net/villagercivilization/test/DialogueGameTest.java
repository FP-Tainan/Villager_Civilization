package net.villagercivilization.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.network.TerritoryMapPayload;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;
import net.villagercivilization.social.Dialogue;
import net.villagercivilization.village.WallLedger;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A conversa com o cidadão conforme a opinião dele, o chão no mapa territorial e a muralha que só
 * se levanta uma vez por aldeia.
 */
public class DialogueGameTest {

    private static final String KEY = "villagercivilization.talk.";

    /** As chaves de tradução de uma fala: a dela, as das frases juntadas a ela e as dos argumentos. */
    private static List<String> keys(Component line) {
        List<String> found = new ArrayList<>();
        collect(line, found);
        return found;
    }

    private static void collect(Component part, List<String> found) {
        if (part.getContents() instanceof TranslatableContents translatable) {
            found.add(translatable.getKey());
            for (Object argument : translatable.getArgs()) {
                if (argument instanceof Component inner) {
                    collect(inner, found);
                }
            }
        }
        part.getSiblings().forEach(sibling -> collect(sibling, found));
    }

    private static void says(GameTestHelper helper, Component line, String key, String what) {
        helper.assertTrue(keys(line).stream().anyMatch(found -> found.startsWith(KEY + key)), what + ": esperava " + key + ", veio " + keys(line));
    }

    @GameTest
    public void opinionDecidesTheConversation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        UUID who = player.getUUID();
        try (KingdomGameTest.World world = new KingdomGameTest.World(helper)) {
            VillageData home = world.village("Prosa", 0, Optional.empty());
            VillageData far = world.village("Longe", 400, Optional.empty());
            home.learn(far.id());
            CitizenProfile citizen = world.citizen(home, "minecraft:farmer");

            // Hostil: manda embora, não conta nada, não faz favor, e a conversa não melhora a opinião.
            citizen.setReputation(who, -40);
            says(helper, Dialogue.greet(player, level, citizen), "greet.hostile", "cumprimento do hostil");
            says(helper, Dialogue.news(player, level, citizen), "news.refuse", "novidades do hostil");
            says(helper, Dialogue.favor(player, level, citizen), "favor.refuse", "favor do hostil");
            says(helper, Dialogue.about(player, level, citizen), "about.refuse", "o hostil não fala de si");
            says(helper, Dialogue.gossip(player, level, citizen), "about.refuse", "o hostil não fala dos outros");
            says(helper, Dialogue.advice(player, level, citizen), "advice.hostile", "o hostil diz como consertar");
            helper.assertValueEqual(citizen.reputationOf(who), -40, "opinião do hostil depois da conversa");

            // Neutro: a primeira conversa do dia rende +1, a segunda não; favor é para amigo.
            citizen.setReputation(who, 0);
            says(helper, Dialogue.greet(player, level, citizen), "greet.neutral", "cumprimento do neutro");
            helper.assertValueEqual(citizen.reputationOf(who), 1, "a primeira conversa do dia");
            Dialogue.greet(player, level, citizen);
            helper.assertValueEqual(citizen.reputationOf(who), 1, "a segunda conversa do dia");
            says(helper, Dialogue.favor(player, level, citizen), "favor.stranger", "favor do neutro");
            says(helper, Dialogue.about(player, level, citizen), "about.work", "o neutro diz o ofício");
            helper.assertTrue(keys(Dialogue.about(player, level, citizen)).stream().noneMatch(found -> found.startsWith(KEY + "about.age")),
                    "o neutro não diz a idade");
            says(helper, Dialogue.gossip(player, level, citizen), "gossip.stranger", "o neutro não fofoca");
            says(helper, Dialogue.advice(player, level, citizen), "advice.home", "quem não tem casa pede uma casa");
            helper.assertTrue(!keys(Dialogue.news(player, level, citizen)).contains(KEY + "news.known"), "o neutro não diz onde ficam as vilas");

            // Amigável: conta onde fica a vila conhecida. Só de conversa a opinião não passa do teto.
            citizen.setReputation(who, Dialogue.SMALL_TALK_CAP);
            says(helper, Dialogue.news(player, level, citizen), "news.known", "novidades do amigável");
            CitizenProfile other = world.citizen(home, "minecraft:farmer");
            other.setReputation(who, Dialogue.SMALL_TALK_CAP);
            Dialogue.greet(player, level, other);
            helper.assertValueEqual(other.reputationOf(who), Dialogue.SMALL_TALK_CAP, "o teto da conversa");

            says(helper, Dialogue.about(player, level, citizen), "about.age", "o amigável diz a idade");
            says(helper, Dialogue.gossip(player, level, citizen), "gossip.", "o amigável comenta a vila");

            // Amigo: fala da família, e faz um favor por dia, uma das comidas de que ele gosta.
            citizen.setReputation(who, 60);
            says(helper, Dialogue.about(player, level, citizen), "about.single", "o amigo fala da família");
            Item gift = citizen.favoriteFoods().stream().map(Identifier::tryParse)
                    .map(id -> id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null))
                    .filter(item -> item != null && item != Items.AIR).findFirst().orElse(Items.BREAD);
            says(helper, Dialogue.favor(player, level, citizen), "favor.friend", "favor do amigo");
            helper.assertValueEqual(player.getInventory().countItem(gift), 1, "o presente do amigo");
            says(helper, Dialogue.favor(player, level, citizen), "favor.too_soon", "o segundo favor do dia");
            helper.assertValueEqual(player.getInventory().countItem(gift), 1, "o presente não vem duas vezes");

            // Amigo próximo: em dobro, com uma esmeralda.
            other.setReputation(who, 90);
            says(helper, Dialogue.favor(player, level, other), "favor.close", "favor do amigo próximo");
            helper.assertValueEqual(player.getInventory().countItem(Items.EMERALD), 1, "a esmeralda do amigo próximo");
        }
        player.discard();
        helper.succeed();
    }

    /** O mapa territorial leva o chão em volta da vila, e não inventa o que não está carregado. */
    @GameTest
    public void territoryMapShowsTheGround(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        VillageData village = new VillageData(UUID.randomUUID(), "Chão", net.villagercivilization.housing.Housing.dimensionOf(level),
                helper.absolutePos(new net.minecraft.core.BlockPos(1, 1, 1)).asLong(), 32, true, Optional.empty(), "", level.getGameTime());
        registry.addVillage(village);
        try {
            TerritoryMapPayload.Terrain terrain = TerritoryMapPayload.of(village, registry, player).terrain();
            int known = 0;
            for (byte color : terrain.colors()) {
                known += color != 0 ? 1 : 0;
            }
            helper.assertTrue(terrain.columns() * terrain.rows() == terrain.colors().length && known > 0,
                    "o mapa deveria trazer o chão em volta da vila: " + known + " células");
            // O meio da grade é o meio da vila.
            double middle = terrain.originX() + terrain.columns() * terrain.cell() / 2.0;
            helper.assertTrue(Math.abs(middle - village.centerPos().getX()) <= terrain.cell() + 1, "a grade deveria estar centrada na vila");
        } finally {
            Villages.dissolve(registry, village);
            player.discard();
        }
        helper.succeed();
    }

    /** As aldeias do jogo nascem mais perto umas das outras: o mod troca o espaçamento delas. */
    @GameTest
    public void villagesAreCloserTogether(GameTestHelper helper) {
        var sets = helper.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE_SET);
        var placement = sets.getValue(Identifier.withDefaultNamespace("villages")).placement();
        helper.assertTrue(placement instanceof net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement spread
                && spread.spacing() == 24 && spread.separation() == 8, "o espaçamento das aldeias deveria ser 24, com separação 8");
        helper.succeed();
    }

    /** Uma aldeia com vários marcadores de muralha é murada uma vez só. */
    @GameTest
    public void aVillageIsWalledOnce(GameTestHelper helper) {
        WallLedger ledger = WallLedger.get(helper.getLevel());
        long start = ChunkPos.pack(1_000_000 + helper.getLevel().getRandom().nextInt(1_000_000), 77);
        helper.assertTrue(!ledger.walled(start), "a aldeia ainda não tem muralha");
        helper.assertTrue(ledger.claim(start), "o primeiro marcador levanta a muralha");
        helper.assertTrue(!ledger.claim(start), "o segundo marcador não levanta outra");
        helper.succeed();
    }
}
