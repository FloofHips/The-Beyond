package com.thebeyond.common.village;

import com.thebeyond.BeyondConfig;
import com.thebeyond.TheBeyond;
import com.thebeyond.common.registry.BeyondBlocks;
import com.thebeyond.common.registry.BeyondTags;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** A hut that joins a village plants a totem seed near it when no seed, standing or lost, is in scream reach. */
final class SeedCover {
    private static final int SCREAM_REACH = 15, SCREAM_BELOW = 17, SCREAM_ABOVE = 15;
    private static final boolean TRACE = Boolean.getBoolean("thebeyond.traceVillages");
    private static final Predicate<BlockState> SEED = s -> s.is(BeyondBlocks.ENATIOUS_TOTEM_SEED.get());
    private static final int[][] AROUND;
    private static int failures;

    static {
        List<int[]> around = new ArrayList<>();
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) >= 2) around.add(new int[]{dx, dz});
            }
        }
        AROUND = around.toArray(new int[0][]);
    }

    private SeedCover() {
    }

    static void cover(ServerLevel level, EnadrakeVillages reg, long village, int x, int base, int z) {
        try {
            long start = TRACE ? System.nanoTime() : 0;
            String result = check(level, reg, village, x, base, z);
            if (TRACE) {
                TheBeyond.LOGGER.info("[villages] seed cover of hut {} {} {}: {} in {} us",
                        x, base, z, result, (System.nanoTime() - start) / 1000);
            }
        } catch (RuntimeException e) {
            if (failures++ == 0) {
                TheBeyond.LOGGER.warn("Enadrake village at {} {} {} could not check its totem seed", x, base, z, e);
            } else if (failures % 100 == 0) {
                TheBeyond.LOGGER.warn("Enadrake villages could not check their totem seed {} times", failures);
            }
        }
    }

    private static String check(ServerLevel level, EnadrakeVillages reg, long village, int x, int base, int z) {
        if (BeyondConfig.ENADRAKES_RESPECT_MOB_GRIEFING.get() && !level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) {
            return "mobGriefing denies it";
        }
        int x0 = x - SCREAM_REACH, x1 = x + SCREAM_REACH, z0 = z - SCREAM_REACH, z1 = z + SCREAM_REACH;
        int y0 = Math.max(base - SCREAM_BELOW, level.getMinBuildHeight());
        int y1 = Math.min(base + SCREAM_ABOVE, level.getMaxBuildHeight() - 1);
        if (reg.lostSeedIn(x0, y0, z0, x1, y1, z1)) return "a lost seed is in reach";
        Boolean seed = seedIn(level, x0, y0, z0, x1, y1, z1);
        if (seed == null) return "a chunk in reach is not loaded";
        if (seed) return "a seed is in reach";
        if (reg.loseGeneratedSeedsIn(village, x0, y0, z0, x1, y1, z1)) return "its generated seed is gone";
        BlockPos spot = nearestFloor(level, x, base - 1, z);
        if (spot == null) return "no End floor with room around";
        level.setBlock(spot, BeyondBlocks.ENATIOUS_TOTEM_SEED.get().defaultBlockState(), Block.UPDATE_ALL);
        return "planted at " + spot.toShortString();
    }

    /** Null when a chunk is not loaded. */
    @Nullable
    private static Boolean seedIn(ServerLevel level, int x0, int y0, int z0, int x1, int y1, int z1) {
        Block seed = BeyondBlocks.ENATIOUS_TOTEM_SEED.get();
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) return null;
                int ax = Math.max(x0, cx << 4) & 15, bx = Math.min(x1, (cx << 4) + 15) & 15;
                int az = Math.max(z0, cz << 4) & 15, bz = Math.min(z1, (cz << 4) + 15) & 15;
                for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                    LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(sy));
                    if (section.hasOnlyAir() || !section.maybeHas(SEED)) continue;
                    int ay = Math.max(y0, sy << 4) & 15, by = Math.min(y1, (sy << 4) + 15) & 15;
                    for (int ly = ay; ly <= by; ly++) {
                        for (int lz = az; lz <= bz; lz++) {
                            for (int lx = ax; lx <= bx; lx++) {
                                if (section.getBlockState(lx, ly, lz).is(seed)) return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    @Nullable
    private static BlockPos nearestFloor(ServerLevel level, int x, int ground, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockPos best = null;
        int bestD = Integer.MAX_VALUE, ties = 0;
        for (int[] o : AROUND) {
            int fx = x + o[0], fz = z + o[1];
            LevelChunk chunk = level.getChunkSource().getChunkNow(fx >> 4, fz >> 4);
            if (chunk == null) continue;
            for (int dy = -2; dy <= 2; dy++) {
                int d = o[0] * o[0] + o[1] * o[1] + dy * dy;
                if (d > bestD || !fits(chunk, m, fx, ground + dy, fz)) continue;
                if (d < bestD) {
                    bestD = d;
                    ties = 0;
                }
                if (level.random.nextInt(++ties) == 0) best = new BlockPos(fx, ground + dy, fz);
            }
        }
        return best;
    }

    private static boolean fits(LevelChunk chunk, BlockPos.MutableBlockPos m, int x, int y, int z) {
        if (!chunk.getBlockState(m.set(x, y, z)).is(BeyondTags.END_FLOOR_BLOCKS)) return false;
        // the totem stands 3 blocks tall on its seed
        for (int up = 1; up <= 3; up++) {
            if (!chunk.getBlockState(m.set(x, y + up, z)).isAir()) return false;
        }
        return true;
    }
}
