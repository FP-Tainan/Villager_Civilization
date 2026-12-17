package net.villagercivilization.housing;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.ArrayList;
import java.util.List;

/**
 * Mede uma casa por dentro: a partir da âncora, espalha-se pelo ar do interior até bater em
 * parede, chão, teto ou porta. Se o espalhamento passa do limite, a casa não é fechada.
 *
 * <p>O custo é limitado por construção (seção 05: "verificações limitadas, sem varrer regiões
 * inteiras"): no máximo {@link #MAX_CELLS} blocos de ar, a até {@link #MAX_RADIUS} da âncora.
 */
public final class HouseScanner {

    public static final int MAX_CELLS = 1500;
    public static final int MAX_RADIUS = 16;
    /** Luz de bloco a partir da qual um ponto conta como iluminado. */
    public static final int LIGHT = 8;

    private HouseScanner() {
    }

    public static HouseScan scan(ServerLevel level, BlockPos anchor) {
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        LongOpenHashSet seen = new LongOpenHashSet();
        LongOpenHashSet doors = new LongOpenHashSet();
        LongOpenHashSet storage = new LongOpenHashSet();
        List<Long> beds = new ArrayList<>();
        int area = 0;
        boolean lit = false;

        // A âncora é uma cama (por onde se passa) ou o bloco de registro (do qual se começa pelos vizinhos).
        if (passable(level, anchor)) {
            enqueue(queue, seen, anchor);
        } else {
            for (Direction direction : Direction.values()) {
                BlockPos next = anchor.relative(direction);
                if (level.isLoaded(next) && passable(level, next)) {
                    enqueue(queue, seen, next);
                }
            }
        }
        if (queue.isEmpty()) {
            return HouseScan.EMPTY;
        }

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
        while (!queue.isEmpty()) {
            pos.set(queue.dequeueLong());
            if (seen.size() > MAX_CELLS || pos.distManhattan(anchor) > MAX_RADIUS * 2
                    || Math.abs(pos.getX() - anchor.getX()) > MAX_RADIUS || Math.abs(pos.getY() - anchor.getY()) > MAX_RADIUS
                    || Math.abs(pos.getZ() - anchor.getZ()) > MAX_RADIUS) {
                return new HouseScan(false, beds, doors.size(), storage.size(), area, lit);
            }

            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof BedBlock) {
                if (state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) {
                    beds.add(pos.asLong());
                }
            } else if (!passable(level, next.setWithOffset(pos, Direction.DOWN)) && passable(level, next.setWithOffset(pos, Direction.UP))) {
                // chão livre: algo firme embaixo e dois blocos de altura, que é o que um morador ocupa
                area++;
            }
            if (!lit && level.getBrightness(LightLayer.BLOCK, pos) >= LIGHT) {
                lit = true;
            }

            for (Direction direction : Direction.values()) {
                next.setWithOffset(pos, direction);
                if (!level.isLoaded(next)) {
                    return new HouseScan(false, beds, doors.size(), storage.size(), area, lit);
                }
                if (passable(level, next)) {
                    enqueue(queue, seen, next);
                    continue;
                }
                BlockState wall = level.getBlockState(next);
                if (wall.getBlock() instanceof DoorBlock) {
                    // a porta tem duas metades; conta a de baixo
                    doors.add(wall.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? next.below().asLong() : next.asLong());
                } else if (wall.hasBlockEntity() && level.getBlockEntity(next) instanceof Container) {
                    storage.add(next.asLong());
                }
            }
        }
        return new HouseScan(true, beds, doors.size(), storage.size(), area, lit);
    }

    private static void enqueue(LongArrayFIFOQueue queue, LongOpenHashSet seen, BlockPos pos) {
        if (seen.add(pos.asLong())) {
            queue.enqueue(pos.asLong());
        }
    }

    /** Por onde o interior se espalha: ar, cama e o que não tem colisão (tocha, tapete não, flor, placa). */
    private static boolean passable(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || state.getBlock() instanceof BedBlock) {
            return true;
        }
        if (state.getBlock() instanceof DoorBlock || !state.getFluidState().isEmpty()) {
            return false;
        }
        return state.getCollisionShape(level, pos).isEmpty();
    }
}
