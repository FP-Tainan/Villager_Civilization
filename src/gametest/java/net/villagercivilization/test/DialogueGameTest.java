package net.villagercivilization.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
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

            // O livro de diálogos veio do pacote de dados, e ao hostil ele dá a fala de hostil.
            helper.assertTrue(net.villagercivilization.social.DialogueBook.all().size() > 80, "o livro de diálogos foi lido");
            Integer worst = net.villagercivilization.social.DialogueBook.entry(net.villagercivilization.social.DialogueBook.all(),
                    Dialogue.facts(player, level, citizen), new java.util.Random(1)).when().opinionMax();
            helper.assertTrue(worst != null && worst <= -25, "a fala que abre a conversa com o hostil é de hostil");
            // Grosseria sempre pesa; o pedido de desculpas rende um pouco, uma vez por dia.
            helper.assertValueEqual(Dialogue.affinity(player, level, citizen, -3), -3, "a grosseria");
            // (o esquentado não aceita desculpa nenhuma; os outros cedem um pouco, uma vez por dia)
            if (citizen.personality().dominantTraits(2).contains("short_tempered")) {
                says(helper, Dialogue.apologize(player, level, citizen), "apology.reject", "o esquentado não aceita desculpas");
                helper.assertValueEqual(citizen.reputationOf(who), -43, "opinião do esquentado");
                citizen.setReputation(who, -41);
            } else {
                says(helper, Dialogue.apologize(player, level, citizen), "apology.accept", "o hostil aceita as desculpas");
                helper.assertValueEqual(citizen.reputationOf(who), -41, "opinião depois das desculpas");
                says(helper, Dialogue.apologize(player, level, citizen), "apology.later", "as desculpas do mesmo dia");
                helper.assertValueEqual(citizen.reputationOf(who), -41, "desculpas não rendem duas vezes");
            }
            CitizenProfile foe = world.citizen(home, "minecraft:farmer");
            foe.setReputation(who, -90);
            says(helper, Dialogue.apologize(player, level, foe), "apology.reject", "o inimigo não aceita desculpas");
            helper.assertValueEqual(foe.reputationOf(who), -90, "opinião do inimigo");
            // Quem viu o jogador bater num vizinho lembra disso na conversa.
            helper.assertTrue(Dialogue.facts(player, level, foe).remembers().isEmpty(), "sem lembranças, nada a cobrar");
            net.villagercivilization.memory.EventRecord blow = new net.villagercivilization.memory.EventRecord(UUID.randomUUID(),
                    net.villagercivilization.reputation.ReputationAction.ATTACK_VILLAGER, who, Optional.of(citizen.id()),
                    "minecraft:overworld", 0L, level.getGameTime(), List.of(foe.id()));
            CitizenRegistry.get(level.getServer()).addEvent(blow);
            net.villagercivilization.reputation.ReputationService.learn(foe, blow, net.villagercivilization.memory.MemorySource.WITNESS, null, level.getGameTime());
            net.villagercivilization.reputation.ReputationService.learn(citizen, blow, net.villagercivilization.memory.MemorySource.INVOLVED, null, level.getGameTime());
            helper.assertTrue(Dialogue.facts(player, level, foe).remembers().contains("attack_villager"), "a testemunha lembra da agressão");
            helper.assertTrue(Dialogue.facts(player, level, citizen).remembers().contains("victim:attack_villager"), "a vítima lembra que foi com ela");
            citizen.setReputation(who, -41);

            // Neutro: a gentileza rende uma vez por dia e no máximo ${MAX}; favor é para amigo.
            CitizenProfile fresh = world.citizen(home, "minecraft:farmer");
            helper.assertTrue(Dialogue.facts(player, level, fresh).firstMeeting(), "quem nunca conversou está no primeiro encontro");
            helper.assertValueEqual(Dialogue.affinity(player, level, fresh, 9), Dialogue.MAX_KINDNESS, "a primeira gentileza do dia");
            helper.assertValueEqual(Dialogue.affinity(player, level, fresh, 2), 0, "a segunda gentileza do dia");
            citizen.setReputation(who, 0);
            says(helper, Dialogue.greet(player, level, citizen), "greet.neutral", "cumprimento do neutro");
            helper.assertValueEqual(citizen.reputationOf(who), 0, "o cumprimento sozinho não rende");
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
            helper.assertValueEqual(Dialogue.affinity(player, level, other, 3), 0, "o teto da conversa");
            other.setReputation(who, Dialogue.SMALL_TALK_CAP - 1);
            helper.assertValueEqual(Dialogue.affinity(player, level, other, 3), 1, "a gentileza para no teto");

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

    /** Quem ouve que a vila não conhece nenhuma outra pode se oferecer para procurar: o pedido de descoberta já sai aceito. */
    @GameTest
    public void theLonelyVillageAsksForNeighbors(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        net.villagercivilization.persistence.CitizenRegistry registry = net.villagercivilization.persistence.CitizenRegistry.get(level.getServer());
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        BlockPos marker = helper.absolutePos(new BlockPos(2, 1, 2));
        player.setPos(marker.getX() + 0.5, marker.getY(), marker.getZ() + 1.5);
        long now = level.getGameTime();
        net.villagercivilization.settlement.VillageData village = net.villagercivilization.settlement.Villages.found(level, marker, player, "").village();
        helper.assertTrue(village != null, "a vila é fundada");
        net.minecraft.world.entity.npc.villager.Villager villager = HousingGameTest.villager(helper, 2.5, 3.5, null);
        try {
            net.villagercivilization.settlement.Villages.assign(level, villager, false);
            net.villagercivilization.citizen.CitizenProfile citizen = net.villagercivilization.citizen.Citizens.resolve(level, villager);
            helper.assertTrue(Dialogue.facts(player, level, citizen).village().contains("knows_none"), "a vila não conhece nenhuma outra");
            helper.assertTrue(!Dialogue.facts(player, level, citizen).village().contains("player_task"), "e o jogador não lhe deve nada");

            Dialogue.seekVillages(player, level, citizen);
            net.villagercivilization.request.RequestData request = net.villagercivilization.request.Requests.active(registry, village).stream()
                    .filter(found -> found.kind() == net.villagercivilization.request.RequestData.Kind.DISCOVER).findFirst().orElse(null);
            helper.assertTrue(request != null, "a vila abre o pedido de descoberta");
            helper.assertTrue(request.acceptedBy().filter(player.getUUID()::equals).isPresent(), "já aceito por quem se ofereceu");
            helper.assertTrue(Dialogue.facts(player, level, citizen).village().contains("player_task"), "agora ele tem um pedido da vila");
            Dialogue.seekVillages(player, level, citizen);
            helper.assertValueEqual(net.villagercivilization.request.Requests.active(registry, village).size(), 1, "oferecer-se de novo não abre outro");
            Dialogue.deliverTasks(player, level, citizen);
            helper.assertValueEqual(request.state(), net.villagercivilization.request.RequestData.State.ACCEPTED, "sem vila encontrada, nada é pago");

            // A ficha da criança mostra brincadeira, não o passatempo de adulto.
            net.villagercivilization.network.CitizenSheetPayload adult = net.villagercivilization.network.CitizenSheetPayload.of(
                    citizen, villager.getId(), player.getUUID(), now, registry);
            helper.assertValueEqual(adult.favoriteActivity(), citizen.favoriteActivity(), "o adulto mostra o passatempo dele");
            long childhood = citizen.birthTime() + 8 * net.villagercivilization.citizen.CitizenProfile.TICKS_PER_YEAR;
            net.villagercivilization.network.CitizenSheetPayload child = net.villagercivilization.network.CitizenSheetPayload.of(
                    citizen, villager.getId(), player.getUUID(), childhood, registry);
            helper.assertTrue(child.favoriteActivity().startsWith("child_"), "aos oito anos, o passatempo era brincar");
        } finally {
            registry.findVillage(village.id()).ifPresent(left -> net.villagercivilization.settlement.Villages.dissolve(registry, left));
            net.villagercivilization.request.Requests.expire(registry, now);
            villager.discard();
            player.discard();
        }
        helper.succeed();
    }

    /** Com a ficha ou a conversa aberta o aldeão fica parado; fechada a tela, ou longe o jogador, ele é solto. */
    @GameTest
    public void theCitizenWaitsWhileTalking(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        net.minecraft.world.entity.npc.villager.Villager villager = HousingGameTest.villager(helper, 2.5, 2.5, null);
        try {
            BlockPos here = helper.absolutePos(new BlockPos(2, 1, 2));
            player.setPos(here.getX() + 2.5, here.getY(), here.getZ() + 0.5);
            Dialogue.hold(player, villager, level.getGameTime());
            villager.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET,
                    new net.minecraft.world.entity.ai.memory.WalkTarget(here.offset(6, 0, 6), 0.5f, 1));
            villager.setDeltaMovement(0.3, 0.0, 0.3);
            Dialogue.tick(level);
            helper.assertTrue(Dialogue.held(villager), "o aldeão espera o jogador");
            helper.assertTrue(villager.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET).isEmpty(), "ele desiste de onde ia");
            helper.assertTrue(villager.getDeltaMovement().horizontalDistanceSqr() == 0.0, "e para de andar");

            // Outro jogador não o solta; quem o prendia, sim.
            ServerPlayer other = helper.makeMockServerPlayerInLevel();
            Dialogue.release(other, villager);
            helper.assertTrue(Dialogue.held(villager), "outro jogador não solta o aldeão");
            other.discard();
            Dialogue.release(player, villager);
            helper.assertTrue(!Dialogue.held(villager), "fechar a tela solta o aldeão");

            // Se o jogador vai embora sem fechar nada, o aldeão não fica esperando para sempre.
            Dialogue.hold(player, villager, level.getGameTime());
            player.setPos(here.getX() + 40.5, here.getY(), here.getZ() + 0.5);
            Dialogue.tick(level);
            helper.assertTrue(!Dialogue.held(villager), "longe o jogador, o aldeão segue a vida");
        } finally {
            villager.discard();
            player.discard();
            Dialogue.clear();
        }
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
