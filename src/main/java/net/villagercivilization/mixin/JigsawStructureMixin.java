package net.villagercivilization.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pools.DimensionPadding;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasLookup;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.villagercivilization.village.VillageTerrain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

/**
 * A aldeia que nasceria em terreno acidentado ou alagado nasce pequena: o salto-de-encaixe dela
 * recebe uma profundidade menor. As outras estruturas de encaixe passam como estão.
 */
@Mixin(JigsawStructure.class)
public abstract class JigsawStructureMixin {

    @WrapOperation(method = "findGenerationPoint", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/pools/JigsawPlacement;addPieces(Lnet/minecraft/world/level/levelgen/structure/Structure$GenerationContext;Lnet/minecraft/core/Holder;Ljava/util/Optional;ILnet/minecraft/core/BlockPos;ZLjava/util/Optional;Lnet/minecraft/world/level/levelgen/structure/structures/JigsawStructure$MaxDistance;Lnet/minecraft/world/level/levelgen/structure/pools/alias/PoolAliasLookup;Lnet/minecraft/world/level/levelgen/structure/pools/DimensionPadding;Lnet/minecraft/world/level/levelgen/structure/templatesystem/LiquidSettings;)Ljava/util/Optional;"))
    private Optional<Structure.GenerationStub> villagercivilization$sizeByTerrain(
            Structure.GenerationContext context, Holder<StructureTemplatePool> pool, Optional<Identifier> jigsaw, int depth,
            BlockPos start, boolean expansionHack, Optional<Heightmap.Types> project, JigsawStructure.MaxDistance distance,
            PoolAliasLookup aliases, DimensionPadding padding, LiquidSettings liquids,
            Operation<Optional<Structure.GenerationStub>> original) {
        return original.call(context, pool, jigsaw, VillageTerrain.depthFor(context, pool, depth, start), start, expansionHack,
                project, distance, aliases, padding, liquids);
    }
}
