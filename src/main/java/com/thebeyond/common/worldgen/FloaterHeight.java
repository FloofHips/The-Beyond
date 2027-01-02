package com.thebeyond.common.worldgen;

import com.mojang.datafixers.util.Either;
import com.thebeyond.api.worldgen.BeyondTerrain;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;

import java.util.stream.IntStream;

public final class FloaterHeight {
    private static final int VANILLA_ISLAND_TOP = 58;
    private static final int[] REACH = {24, 32, 48, 64, 80, 96, 128, 160, 200};
    private static final int BEARINGS = 12;
    private static final int STEP = 4;

    private FloaterHeight() {}

    public static Structure.GenerationStub besideIsland(Structure.GenerationStub stub, LevelHeightAccessor world) {
        StructurePiecesBuilder pieces = stub.getPiecesBuilder();
        int dy = pieces.isEmpty() ? 0 : offset(pieces.getBoundingBox(), stub.position(), world);
        pieces.offsetPiecesVertically(dy);
        return new Structure.GenerationStub(stub.position().above(dy), Either.right(pieces));
    }

    private static int offset(BoundingBox box, BlockPos at, LevelHeightAccessor world) {
        int min = world.getMinBuildHeight(), max = world.getMaxBuildHeight() - 1;
        for (int reach : REACH) {
            int[] offsets = IntStream.range(0, BEARINGS).flatMap(i -> {
                double angle = i * 2 * Math.PI / BEARINGS;
                return BeyondTerrain.streamPancakeTops(at.getX() + (int) Math.round(reach * Math.cos(angle)),
                        at.getZ() + (int) Math.round(reach * Math.sin(angle)), min, max);
            }).map(top -> Mth.clamp(top - VANILLA_ISLAND_TOP, min - box.minY(), max - box.maxY()))
                    .filter(dy -> isClear(box, dy)).toArray();
            if (offsets.length > 0) return offsets[Math.floorMod(at.getY(), offsets.length)];
        }
        return 0;
    }

    private static boolean isClear(BoundingBox box, int dy) {
        for (int x = box.minX(); x < box.maxX() + STEP; x += STEP) {
            for (int z = box.minZ(); z < box.maxZ() + STEP; z += STEP) {
                if (BeyondTerrain.findSurfaceTop(Math.min(x, box.maxX()), Math.min(z, box.maxZ()),
                        box.minY() + dy, box.maxY() + dy) != Integer.MIN_VALUE) return false;
            }
        }
        return true;
    }
}
