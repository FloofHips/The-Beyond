package com.thebeyond.common.entity.util.rift;

import com.thebeyond.common.block.RiftLightBlock;
import com.thebeyond.common.registry.BeyondBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;

/** Keeps invisible light blocks in the opening of a rift, since the light engine only asks blocks. */
public final class RiftLights {

    private static final int UPDATE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private final Set<BlockPos> lit = new HashSet<>();

    public void update(final Level level, final BlockPos foot, final Vec3 along, final RiftShape shape, final int levelAtFoot) {
        int columns = shape.width() / RiftShape.CELLS_PER_BLOCK - 2 * RiftShapeFactory.MARGIN;
        int rows = shape.height() / RiftShape.CELLS_PER_BLOCK - 2 * RiftShapeFactory.MARGIN;
        int spread = Math.round(columns / 4.0F);
        Set<BlockPos> spots = new HashSet<>();
        for (int side = -1; side <= 1; side++) {
            // whole blocks from the foot, so that a rotated copy of a structure finds the lights it was saved with
            BlockPos spot = findSpot(level, BlockPos.containing(foot.getCenter().add(along.scale(side * spread))), rows);
            if (spot != null) {
                spots.add(spot);
            }
        }
        this.lit.addAll(spots);
        this.lit.removeIf(spot -> {
            boolean on = levelAtFoot > 0 && spots.contains(spot);
            if (level.isLoaded(spot)) {
                BlockState there = level.getBlockState(spot);
                BlockState wanted = there.getFluidState().createLegacyBlock();
                if (on) {
                    int brightness = Math.min(LightEngine.MAX_LEVEL, levelAtFoot + spot.getY() - foot.getY());
                    wanted = BeyondBlocks.RIFT_LIGHT.get().defaultBlockState().setValue(RiftLightBlock.LEVEL, brightness)
                            .setValue(RiftLightBlock.WATERLOGGED, !there.getFluidState().isEmpty());
                }
                if (there != wanted && (on || there.is(BeyondBlocks.RIFT_LIGHT))) {
                    level.setBlock(spot, wanted, UPDATE_FLAGS);
                }
            }
            return !on;
        });
    }

    @Nullable
    private static BlockPos findSpot(final Level level, final BlockPos foot, final int rows) {
        if (level.isLoaded(foot)) {
            for (BlockPos spot : BlockPos.betweenClosed(foot.above(rows / 2), foot.above(rows - 1))) {
                BlockState there = level.getBlockState(spot);
                if (there.isAir() || there.is(BeyondBlocks.RIFT_LIGHT) || there == Blocks.WATER.defaultBlockState()) {
                    return spot.immutable();
                }
            }
        }
        return null;
    }
}
