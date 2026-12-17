package net.villagercivilization.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.citizen.VitalState;
import net.villagercivilization.housing.HouseData;
import net.villagercivilization.housing.Housing;
import net.villagercivilization.network.VillageSheetPayload;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.settlement.SettlementTier;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;
import net.villagercivilization.village.VillageContent;

/**
 * Vilas, nomes, territórios e fundação (0.4). Cada cenário faz tudo num tick só e desfaz a vila
 * que criou, para não ocupar o chão dos outros testes.
 */
public class SettlementGameTest {

    private static Villager villager(GameTestHelper helper, double x, double z) {
        Villager villager = EntityTypes.VILLAGER.create(helper.getLevel(), EntitySpawnReason.MOB_SUMMONED);
        helper.assertTrue(villager != null, "deveria criar o aldeão");
        villager.setPos(helper.absoluteVec(new Vec3(x, 1, z)));
        villager.setNoAi(true);
        helper.getLevel().addFreshEntity(villager);
        return villager;
    }

    /** O jogador funda uma vila, ela ganha moradores, opinião sobre ele, e some com o marco. */
    @GameTest(maxTicks = 20)
    public void playerFoundsAVillage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        BlockPos marker = helper.absolutePos(new BlockPos(1, 1, 1));
        player.setPos(marker.getX() + 0.5, marker.getY(), marker.getZ() + 2.5);

        Villages.Founding founding = Villages.found(level, marker, player, "  Vale   do Teste ");
        helper.assertTrue(founding.ok() && !founding.adopted(), "o lugar está livre: a vila é fundada");
        VillageData village = founding.village();
        try {
            helper.assertValueEqual(village.name(), "Vale do Teste", "nome escolhido pelo jogador");
            helper.assertTrue(village.marked() && village.founder().filter(player.getUUID()::equals).isPresent(), "fundada por ele, com marco");
            helper.assertValueEqual(village.radius(), Villages.INITIAL_RADIUS, "raio inicial");
            helper.assertTrue(Villages.villageAt(level, marker.offset(30, 5, 0)).filter(here -> here == village).isPresent(), "o território cobre a vizinhança");
            helper.assertTrue(Villages.villageAt(level, marker.offset(60, 0, 0)).filter(here -> here == village).isEmpty(), "e acaba no raio");

            // Sem sobreposição territorial: outro marco ali perto não funda nada.
            Villages.Founding second = Villages.found(level, marker.offset(70, 0, 0), player, "");
            helper.assertTrue(!second.ok() && second.blocker() == village, "perto demais da primeira");
            helper.assertValueEqual(registry.villages().stream().filter(other -> other.name().equals("Vale do Teste")).count(), 1L, "uma vila só");

            helper.assertTrue(!Villages.rename(registry, village, "   "), "nome vazio não serve");
            helper.assertTrue(Villages.rename(registry, village, "Pedra do Teste"), "o nome pode mudar");

            // Quem está no território e não é de vila nenhuma passa a ser desta.
            Villager first = villager(helper, 2.5, 2.5);
            Villager second2 = villager(helper, 3.5, 3.5);
            helper.assertTrue(Villages.assign(level, first, false).filter(here -> here == village).isPresent(), "o primeiro entra na vila");
            Villages.assign(level, second2, false);
            CitizenProfile a = Citizens.resolve(level, first);
            CitizenProfile b = Citizens.resolve(level, second2);
            helper.assertValueEqual(Villages.members(registry, village).size(), 2, "população");
            helper.assertValueEqual(a.origin(), "Pedra do Teste", "a primeira vila é a terra dele");

            VillageSheetPayload sheet = VillageSheetPayload.of(village, registry, player, level.getServer());
            helper.assertValueEqual(sheet.population(), 2, "população no painel");
            helper.assertValueEqual(sheet.homeless(), 2, "sem casa no painel");
            helper.assertValueEqual(sheet.tier(), SettlementTier.OUTPOST.id(), "categoria");
            helper.assertValueEqual(sheet.founder(), player.getScoreboardName(), "fundador no painel");

            // A reputação comunitária é a média; hostil, a vila expulsa.
            helper.assertTrue(!Villages.shouldExpel(level, first, player), "neutro não é expulso");
            a.setReputation(player.getUUID(), -70);
            helper.assertValueEqual(Villages.communityReputation(registry, village, player.getUUID()), -35, "média das opiniões");
            Villages.clear();
            helper.assertTrue(Villages.shouldExpel(level, second2, player), "a vila quer o hostil fora, mesmo quem não tem nada contra ele");
            player.setPos(marker.getX() + 80.5, marker.getY(), marker.getZ());
            helper.assertTrue(!Villages.shouldExpel(level, second2, player), "fora do território, ninguém o persegue");

            // Quebrar o marco dissolve a vila fundada.
            Villages.markerRemoved(level, marker);
            helper.assertTrue(registry.findVillage(village.id()).isEmpty(), "a vila se dissolveu");
            helper.assertTrue(a.home().village().isEmpty() && b.home().village().isEmpty(), "e ninguém mais é dela");
            first.discard();
            second2.discard();
        } finally {
            registry.findVillage(village.id()).ifPresent(left -> Villages.dissolve(registry, left));
            player.discard();
        }
        helper.succeed();
    }

    /** A comunidade que já existia é reconhecida pela casa do aldeão, aceita um marco e some se todos morrem. */
    @GameTest(maxTicks = 120)
    public void existingCommunityIsRecognized(GameTestHelper helper) {
        HousingGameTest.buildHouse(helper, 2);
        ServerLevel level = helper.getLevel();
        HousingGameTest.afterLight(helper, () -> {
            CitizenRegistry registry = CitizenRegistry.get(level.getServer());
            BlockPos bed = helper.absolutePos(new BlockPos(2, 1, 1));
            Villager villager = villager(helper, 4.5, 4.5);
            // O aldeão toma a cama como o jogo faz: é a cama ocupada que faz o jogo ver ali uma vila.
            helper.assertTrue(level.getPoiManager().take(type -> type.is(PoiTypes.HOME), (type, pos) -> pos.equals(bed), bed, 1).isPresent(),
                    "a cama deveria estar livre");
            villager.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), bed));
            helper.assertTrue(Housing.settle(level, villager), "o aldeão com cama fica com casa");
            CitizenProfile profile = Citizens.resolve(level, villager);
            HouseData house = Housing.houseOf(registry, profile).orElseThrow();

            helper.assertTrue(Villages.assign(level, villager, false).isEmpty(), "sem reconhecer, não há vila aqui");
            VillageData village = Villages.assign(level, villager, true).orElse(null);
            helper.assertTrue(village != null, "onde há camas o jogo vê uma vila, e ela é reconhecida");
            try {
                helper.assertTrue(!village.marked() && village.founder().isEmpty(), "reconhecida: sem marco e sem fundador");
                helper.assertTrue(!village.name().isBlank(), "ganhou um nome");
                helper.assertTrue(profile.home().village().filter(village.id()::equals).isPresent(), "o morador é dela");
                helper.assertTrue(Villages.houses(registry, village).contains(house), "a casa fica no território");
                helper.assertValueEqual(Villages.assign(level, villager, true).orElse(null), village, "reconhecer de novo não cria outra");

                // Um marco posto dentro dela vira o marco dela, e ela continua sem dono.
                BlockPos marker = helper.absolutePos(new BlockPos(4, 1, 4));
                Villages.Founding founding = Villages.found(level, marker, null, "Outra");
                helper.assertTrue(founding.adopted() && founding.village() == village, "o marco é adotado pela vila que já existe");
                helper.assertTrue(village.marked() && village.center() == marker.asLong() && village.founder().isEmpty(), "o centro passa a ser o marco");
                Villages.markerRemoved(level, marker);
                helper.assertTrue(!village.marked() && registry.findVillage(village.id()).isPresent(), "sem o marco ela continua existindo");

                // Sem ninguém vivo, a vila reconhecida é abandonada.
                Villages.refresh(registry, village);
                helper.assertTrue(registry.findVillage(village.id()).isPresent(), "com morador, fica");
                profile.setState(VitalState.DEAD);
                Villages.refresh(registry, village);
                helper.assertTrue(registry.findVillage(village.id()).isEmpty(), "vazia, some");
            } finally {
                registry.findVillage(village.id()).ifPresent(left -> Villages.dissolve(registry, left));
                villager.discard();
            }
            helper.succeed();
        });
    }

    /** A vila gerada pelo jogo (a que tem sino) já vem com o Marco da Vila, ao lado do sino, uma vez só. */
    @GameTest(maxTicks = 120)
    public void generatedVillageGetsItsMarker(GameTestHelper helper) {
        HousingGameTest.buildHouse(helper, 2);
        ServerLevel level = helper.getLevel();
        HousingGameTest.afterLight(helper, () -> {
            CitizenRegistry registry = CitizenRegistry.get(level.getServer());
            BlockPos bed = helper.absolutePos(new BlockPos(2, 1, 1));
            // O sino só existe durante este instante, para não virar o centro da vila de outro cenário.
            BlockPos bell = helper.absolutePos(new BlockPos(4, 1, 4));
            level.setBlockAndUpdate(bell, Blocks.BELL.defaultBlockState());
            Villager villager = villager(helper, 5.5, 5.5);
            helper.assertTrue(level.getPoiManager().take(type -> type.is(PoiTypes.HOME), (type, pos) -> pos.equals(bed), bed, 1).isPresent(),
                    "a cama deveria estar livre");
            villager.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), bed));
            Housing.settle(level, villager);

            VillageData village = Villages.assign(level, villager, true).orElse(null);
            helper.assertTrue(village != null, "a vila é reconhecida");
            try {
                BlockPos marker = village.centerPos();
                helper.assertTrue(village.marked() && village.founder().isEmpty(), "veio com marco, e sem dono");
                helper.assertTrue(level.getBlockState(marker).is(VillageContent.VILLAGE_MARKER), "o marco está no centro");
                helper.assertTrue(marker.closerThan(bell, 6) && !marker.equals(bell), "ao lado do sino");
                helper.assertTrue(level.getBlockState(bell).is(Blocks.BELL), "o sino continua lá");

                // Quem quebra o marco não ganha outro.
                level.setBlockAndUpdate(marker, Blocks.AIR.defaultBlockState());
                helper.assertTrue(!village.marked() && registry.findVillage(village.id()).isPresent(), "sem marco, a vila continua");
                helper.assertTrue(!Villages.offerMarker(level, village), "o marco só vem uma vez");
            } finally {
                level.setBlockAndUpdate(bell, Blocks.AIR.defaultBlockState());
                registry.findVillage(village.id()).ifPresent(left -> Villages.dissolve(registry, left));
                villager.discard();
            }
            helper.succeed();
        });
    }
}
