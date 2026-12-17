package net.villagercivilization.village;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.villagercivilization.VillagerCivilization;

import java.util.Set;

/**
 * O que a vila murada registra: o Guarda da Aldeia e o marcador que vira muralha.
 * Os dois vieram do Codex Arcanum (mod {@code thaumcraft}), do mesmo autor.
 */
public final class VillageContent {

    public static final EntityType<VillageGuardEntity> VILLAGE_GUARD = entity("village_guard",
            FabricEntityType.Builder.createMob(VillageGuardEntity::new, MobCategory.CREATURE,
                            mob -> mob.defaultAttributes(VillageGuardEntity::attributes))
                    .sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(10));

    /** Invisível e sem item: só existe dentro do molde {@code wall_gen_*}, até a muralha ser desenhada. */
    public static final Block VILLAGE_WALL_GEN = block("village_wall_gen",
            new VillageWallGenBlock(properties("village_wall_gen").strength(-1.0f, 3600000.0f).noOcclusion().noLootTable()));

    public static final BlockEntityType<VillageWallGenBlockEntity> VILLAGE_WALL_GEN_ENTITY =
            Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, VillagerCivilization.id("village_wall_gen"),
                    new BlockEntityType<>(VillageWallGenBlockEntity::new, Set.of(VILLAGE_WALL_GEN)));

    private VillageContent() {
    }

    public static void init() {
        FabricDefaultAttributeRegistry.register(VILLAGE_GUARD, VillageGuardEntity.attributes());
        VillagePieces.init();
    }

    private static <T extends net.minecraft.world.entity.Entity> EntityType<T> entity(String name, EntityType.Builder<T> builder) {
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, VillagerCivilization.id(name));
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
    }

    private static BlockBehaviour.Properties properties(String name) {
        return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, VillagerCivilization.id(name)));
    }

    private static Block block(String name, Block block) {
        Identifier id = VillagerCivilization.id(name);
        return Registry.register(BuiltInRegistries.BLOCK, id, block);
    }
}
