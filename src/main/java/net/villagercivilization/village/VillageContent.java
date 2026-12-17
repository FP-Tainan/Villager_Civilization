package net.villagercivilization.village;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.villagercivilization.VillagerCivilization;
import net.villagercivilization.housing.HouseRegisterBlock;
import net.villagercivilization.request.RequestBoardBlock;
import net.villagercivilization.settlement.VillageMarkerBlock;

import java.util.Set;

/**
 * Os blocos e entidades do mod: o Registro de Residência, o Guarda da Aldeia e o marcador que
 * vira muralha. Os dois últimos vieram do Codex Arcanum (mod {@code thaumcraft}), do mesmo autor.
 */
public final class VillageContent {

    public static final EntityType<VillageGuardEntity> VILLAGE_GUARD = entity("village_guard",
            FabricEntityType.Builder.createMob(VillageGuardEntity::new, MobCategory.CREATURE,
                            mob -> mob.defaultAttributes(VillageGuardEntity::attributes))
                    .sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(10));

    /** Invisível e sem item: só existe dentro do molde {@code wall_gen_*}, até a muralha ser desenhada. */
    public static final Block VILLAGE_WALL_GEN = block("village_wall_gen",
            new VillageWallGenBlock(properties("village_wall_gen").strength(-1.0f, 3600000.0f).noOcclusion().noLootTable()));

    /** O Registro de Residência: posto dentro de uma construção, registra-a como casa. */
    public static final Block HOUSE_REGISTER = block("house_register",
            new HouseRegisterBlock(properties("house_register").strength(2.0f).sound(BlockSoundSets.WOOD).ignitedByLava()));

    public static final Item HOUSE_REGISTER_ITEM = Registry.register(BuiltInRegistries.ITEM, VillagerCivilization.id("house_register"),
            new BlockItem(HOUSE_REGISTER, new Item.Properties()
                    .setId(ResourceKey.create(Registries.ITEM, VillagerCivilization.id("house_register"))).useBlockDescriptionPrefix()));

    /** O Marco da Vila: posto num lugar livre, funda uma vila com centro nele. */
    public static final Block VILLAGE_MARKER = block("village_marker",
            new VillageMarkerBlock(properties("village_marker").strength(3.0f, 6.0f).sound(BlockSoundSets.STONE).requiresCorrectToolForDrops()));

    public static final Item VILLAGE_MARKER_ITEM = Registry.register(BuiltInRegistries.ITEM, VillagerCivilization.id("village_marker"),
            new BlockItem(VILLAGE_MARKER, new Item.Properties()
                    .setId(ResourceKey.create(Registries.ITEM, VillagerCivilization.id("village_marker"))).useBlockDescriptionPrefix()));

    /** O Quadro de Pedidos: dentro de uma vila, mostra o que os moradores dela estão pedindo. */
    public static final Block REQUEST_BOARD = block("request_board",
            new RequestBoardBlock(properties("request_board").strength(2.0f).sound(BlockSoundSets.WOOD).ignitedByLava()));

    public static final Item REQUEST_BOARD_ITEM = Registry.register(BuiltInRegistries.ITEM, VillagerCivilization.id("request_board"),
            new BlockItem(REQUEST_BOARD, new Item.Properties()
                    .setId(ResourceKey.create(Registries.ITEM, VillagerCivilization.id("request_board"))).useBlockDescriptionPrefix()));

    /** O Porto: dentro de uma vila e perto da água, liga-a por mar às outras vilas com porto. */
    public static final Block PORT = block("port",
            new net.villagercivilization.road.PortBlock(properties("port").strength(2.5f).sound(BlockSoundSets.WOOD).ignitedByLava()));

    public static final Item PORT_ITEM = Registry.register(BuiltInRegistries.ITEM, VillagerCivilization.id("port"),
            new BlockItem(PORT, new Item.Properties()
                    .setId(ResourceKey.create(Registries.ITEM, VillagerCivilization.id("port"))).useBlockDescriptionPrefix()));

    /** O Convite de Residência: ligado a uma casa registrada, convida um cidadão a morar nela. */
    public static final Item HOUSE_INVITATION = Registry.register(BuiltInRegistries.ITEM, VillagerCivilization.id("house_invitation"),
            new Item(new Item.Properties().stacksTo(16)
                    .setId(ResourceKey.create(Registries.ITEM, VillagerCivilization.id("house_invitation")))));

    public static final BlockEntityType<VillageWallGenBlockEntity> VILLAGE_WALL_GEN_ENTITY =
            Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, VillagerCivilization.id("village_wall_gen"),
                    new BlockEntityType<>(VillageWallGenBlockEntity::new, Set.of(VILLAGE_WALL_GEN)));

    private VillageContent() {
    }

    public static void init() {
        FabricDefaultAttributeRegistry.register(VILLAGE_GUARD, VillageGuardEntity.attributes());
        VillagePieces.init();
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
            output.accept(HOUSE_REGISTER_ITEM);
            output.accept(HOUSE_INVITATION);
            output.accept(VILLAGE_MARKER_ITEM);
            output.accept(REQUEST_BOARD_ITEM);
            output.accept(PORT_ITEM);
        });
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
