package net.villagercivilization.village;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

import java.util.Arrays;

/**
 * O chão onde a aldeia vai nascer decide o tamanho dela. Em terreno plano e seco, a aldeia
 * inteira, com muralha. Em terreno acidentado ou cortado por água, uma aldeia pequena e sem
 * muralha: a grande saía quebrada, com casas penduradas no morro e a muralha debaixo d'água.
 */
public final class VillageTerrain {

    /** Até onde se olha em volta do centro, e de quantos em quantos blocos. */
    public static final int REACH = 64;
    public static final int STEP = 16;
    /** O desnível tolerado entre o chão baixo e o chão alto, descontados os extremos. */
    public static final int MAX_SLOPE = 12;
    /** A parte do chão que pode estar debaixo d'água. */
    public static final double MAX_WATER = 0.10;
    /** A profundidade do salto-de-encaixe da aldeia pequena (a do jogo é 6). */
    public static final int SMALL_DEPTH = 3;
    /** Com menos peças que isto, a aldeia é pequena e não leva muralha. */
    public static final int WALL_PIECES = 30;

    private VillageTerrain() {
    }

    /**
     * Se o chão serve para uma aldeia grande.
     *
     * @param heights a altura do chão firme em cada ponto medido
     * @param wet     quantos desses pontos estão debaixo d'água
     */
    public static boolean flat(int[] heights, int wet) {
        if (heights.length == 0) {
            return true;
        }
        if (wet > heights.length * MAX_WATER) {
            return false;
        }
        // Um pico ou um buraco isolado não condena o lugar: contam os 80% do meio.
        int[] sorted = heights.clone();
        Arrays.sort(sorted);
        int low = sorted[sorted.length / 10];
        int high = sorted[sorted.length - 1 - sorted.length / 10];
        return high - low <= MAX_SLOPE;
    }

    /** A profundidade com que a aldeia é gerada: a do jogo no plano, {@link #SMALL_DEPTH} no acidentado. */
    public static int depthFor(Structure.GenerationContext context, Holder<StructureTemplatePool> pool, int depth, BlockPos start) {
        boolean village = pool.unwrapKey().map(key -> key.identifier().getPath().startsWith("village/")).orElse(false);
        if (!village || depth <= SMALL_DEPTH) {
            return depth;
        }
        int side = REACH * 2 / STEP + 1;
        int[] heights = new int[side * side];
        int wet = 0;
        int sea = context.chunkGenerator().getSeaLevel();
        int n = 0;
        for (int dx = -REACH; dx <= REACH; dx += STEP) {
            for (int dz = -REACH; dz <= REACH; dz += STEP) {
                int floor = context.chunkGenerator().getFirstOccupiedHeight(start.getX() + dx, start.getZ() + dz,
                        Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
                heights[n++] = floor;
                wet += floor < sea ? 1 : 0;
            }
        }
        return flat(heights, wet) ? depth : SMALL_DEPTH;
    }
}
