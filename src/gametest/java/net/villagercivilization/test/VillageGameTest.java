package net.villagercivilization.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.phys.Vec3;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.village.VillageContent;
import net.villagercivilization.village.VillageGuardEntity;
import net.villagercivilization.village.VillagePieces;

import java.util.List;

/** O guarda e as peças de defesa que vieram do Codex Arcanum. */
public class VillageGameTest {

    /** O guarda não é um aldeão vanilla, mas é cidadão: entra pela tag e a "profissão" é o tipo dele. */
    @GameTest(maxTicks = 20)
    public void guardIsCitizen(GameTestHelper helper) {
        VillageGuardEntity guard = VillageContent.VILLAGE_GUARD.create(helper.getLevel(), EntitySpawnReason.MOB_SUMMONED);
        helper.assertTrue(guard != null, "deveria criar o guarda");
        guard.setPos(helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        guard.setNoAi(true);
        helper.getLevel().addFreshEntity(guard);

        CitizenProfile profile = Citizens.find(helper.getLevel(), guard).orElse(null);
        helper.assertTrue(profile != null, "o guarda deveria ter um cidadão no registro");
        helper.assertValueEqual(profile.profession(), "villagercivilization:village_guard", "profissão");
        helper.succeed();
    }

    /** A torre, o forte e o marcador da muralha entram na piscina de casas das cinco aldeias, e os moldes existem. */
    @GameTest(maxTicks = 20)
    public void defensePiecesAreInEveryVillage(GameTestHelper helper) {
        var pools = helper.getLevel().registryAccess().lookupOrThrow(Registries.TEMPLATE_POOL);
        var templates = helper.getLevel().getServer().getStructureTemplateManager();
        for (String variant : List.of("plains", "desert", "savanna", "snowy", "taiga")) {
            StructureTemplatePool pool = pools.getValue(Identifier.withDefaultNamespace("village/" + variant + "/houses"));
            helper.assertTrue(pool != null, "piscina de casas de " + variant);
            for (String piece : List.of("watchtower", "keep", "wall_gen")) {
                String name = "village/" + piece + "_" + variant;
                helper.assertTrue(VillagePieces.quantas(pool, "villagercivilization:" + name) > 0, name + " deveria estar na piscina");
                helper.assertTrue(templates.get(Identifier.fromNamespaceAndPath("villagercivilization", name)).isPresent(), "molde " + name);
            }
        }
        helper.succeed();
    }
}
