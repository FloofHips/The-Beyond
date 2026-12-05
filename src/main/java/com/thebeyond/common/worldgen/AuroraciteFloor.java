package com.thebeyond.common.worldgen;

import com.thebeyond.common.registry.BeyondTags;
import net.minecraft.world.level.biome.BiomeSource;

/** The auroracite floor follows the column's bottom biome in the Beyond, and elsewhere needs a floor biome the End can place. */
public final class AuroraciteFloor {
    private record Verdict(BiomeSource source, boolean floor) {}

    private static volatile Verdict verdict;

    private AuroraciteFloor() {}

    public static boolean at(BiomeSource source, int blockX, int blockZ) {
        if (source instanceof BeyondEndBiomeSource beyond) return beyond.hasAuroraciteFloor(blockX, blockZ);
        Verdict v = verdict;
        if (v == null || v.source() != source) {
            v = new Verdict(source, source.possibleBiomes().stream().anyMatch(h -> h.is(BeyondTags.HAS_AURORACITE_FLOOR)));
            verdict = v;
        }
        return v.floor();
    }

    public static void reset() {
        verdict = null;
    }
}
