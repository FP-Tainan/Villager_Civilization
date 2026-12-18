package net.villagercivilization.road;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.villagercivilization.Config;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Needs;
import net.villagercivilization.housing.Housing;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;

import java.util.List;
import java.util.Random;

/**
 * Os saqueadores das estradas. Com o jogador por perto, eles aparecem de verdade à beira de uma
 * estrada conferida. Longe dele, o assalto é uma chance por viagem: a família chega mais tarde e
 * assustada, e as duas vilas ficam sabendo que a estrada está perigosa, o que vira pedido de
 * patrulha no quadro. A estrada patrulhada fica segura por alguns dias.
 */
public final class Bandits {

    /** A chance de uma viagem por estrada sem patrulha ser assaltada, se a configuração não disser outra. */
    public static final float AMBUSH_CHANCE = 0.2f;
    /** Por quanto tempo as estradas de uma vila ficam seguras depois de patrulhadas: três dias. */
    public static final long SAFE_TIME = 72000;
    /** O que o assalto tira da segurança de cada viajante. */
    public static final int FEAR = 40;
    /** De quanto em quanto tempo se vê se aparecem saqueadores perto de um jogador na estrada. */
    public static final int INTERVAL = 600;
    public static final float SPAWN_CHANCE = 0.25f;
    /** Não aparecem mais saqueadores se já há este tanto por perto. */
    public static final int MAX_NEARBY = 3;
    /** A marca dos saqueadores de estrada, para os abates da patrulha. */
    public static final String TAG = "villagercivilization.road_bandit";

    private Bandits() {
    }

    public static boolean safe(VillageData village, long now) {
        return now < village.links().safeUntil();
    }

    /** Marca as estradas da vila como patrulhadas. */
    public static void patrolled(CitizenRegistry registry, VillageData village, long now) {
        village.links().setRaided(false);
        village.links().setSafeUntil(now + SAFE_TIME);
        registry.setDirty();
    }

    /**
     * Se a viagem que sai agora é assaltada. A sorte sai das duas vilas e da hora, não de um dado
     * solto: a mesma partida tem sempre o mesmo destino. Basta uma das vilas ter patrulhado.
     */
    public static boolean ambushed(VillageData from, VillageData to, long now) {
        if (safe(from, now) || safe(to, now)) {
            return false;
        }
        long seed = from.id().getLeastSignificantBits() ^ to.id().getMostSignificantBits() ^ (now * 0x9E3779B97F4A7C15L);
        return new Random(seed).nextFloat() < Config.get().ambushChance;
    }

    /** O assalto: os viajantes chegam assustados, e as duas vilas sabem que a estrada está perigosa. */
    public static void ambush(CitizenRegistry registry, List<CitizenProfile> family, VillageData from, VillageData to) {
        for (CitizenProfile member : family) {
            Needs needs = member.needs();
            member.setNeeds(new Needs(needs.hunger(), needs.energy(), Math.max(0, needs.safety() - FEAR), needs.social(), needs.satisfaction()));
        }
        from.links().setRaided(true);
        to.links().setRaided(true);
        registry.setDirty();
    }

    // ------------------------------------------------------------------ com o jogador por perto

    public static void tick(ServerLevel level) {
        if (!Villages.automatic || !Config.get().banditSpawns || (level.getGameTime() + 250) % INTERVAL != 0) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            if (!player.isSpectator() && !player.isCreative() && level.getRandom().nextFloat() < SPAWN_CHANCE) {
                spawnNear(level, player);
            }
        }
    }

    /**
     * Faz aparecer um bando perto do jogador, se ele está numa estrada entre vilas, fora do
     * território delas, e ninguém a patrulhou. Devolve quantos saqueadores apareceram.
     */
    public static int spawnNear(ServerLevel level, ServerPlayer player) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        BlockPos pos = player.blockPosition();
        if (!onRoad(level, pos) || Villages.villageAt(level, pos).isPresent() || !dangerousHere(registry, level, pos)) {
            return 0;
        }
        if (level.getEntitiesOfClass(Pillager.class, new AABB(pos).inflate(48)).size() >= MAX_NEARBY) {
            return 0;
        }
        RandomSource random = level.getRandom();
        int spawned = 0;
        double angle = random.nextDouble() * Math.PI * 2;
        for (int n = 0, band = 2 + random.nextInt(2); n < band; n++) {
            int x = pos.getX() + (int) (Math.cos(angle) * 18) + random.nextInt(5) - 2;
            int z = pos.getZ() + (int) (Math.sin(angle) * 18) + random.nextInt(5) - 2;
            BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (!level.getFluidState(at.below()).isEmpty() || Villages.villageAt(level, at).isPresent()) {
                continue;
            }
            Entity bandit = EntityTypes.PILLAGER.spawn(level, at, EntitySpawnReason.EVENT);
            if (bandit != null) {
                bandit.addTag(TAG);
                spawned++;
            }
        }
        return spawned;
    }

    /** Se há um bloco de estrada sob os pés ou logo ao lado. */
    public static boolean onRoad(ServerLevel level, BlockPos pos) {
        for (BlockPos near : BlockPos.betweenClosed(pos.offset(-2, -2, -2), pos.offset(2, 0, 2))) {
            if (level.getBlockState(near).is(Roads.ROAD)) {
                return true;
            }
        }
        return false;
    }

    /** Se {@code pos} está ao alcance de uma estrada conferida de alguma vila sem patrulha. */
    private static boolean dangerousHere(CitizenRegistry registry, ServerLevel level, BlockPos pos) {
        String dimension = Housing.dimensionOf(level);
        long now = level.getGameTime();
        for (VillageData village : registry.villages()) {
            // O bando que levou a peça do ferreiro continua na estrada, com patrulha ou sem.
            boolean gang = net.villagercivilization.intrigue.Intrigues.banditsHold(registry, village);
            if (!village.dimension().equals(dimension) || (safe(village, now) && !gang)) {
                continue;
            }
            for (VillageLinks.Link link : village.links().all()) {
                VillageData other = registry.findVillage(link.to()).orElse(null);
                double reach = link.length() + Roads.REACH;
                if (!link.sea() && other != null && (gang || !safe(other, now)) && village.distanceSqr(pos) <= reach * reach) {
                    return true;
                }
            }
        }
        return false;
    }
}
