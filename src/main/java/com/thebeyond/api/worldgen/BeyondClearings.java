package com.thebeyond.api.worldgen;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

@ApiStatus.Experimental
public final class BeyondClearings {
    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();
    private static final Clearing[] NONE = {};

    private BeyondClearings() {}

    @FunctionalInterface
    public interface Source {
        @Nullable Clearing nearest(int blockX, int blockZ);
    }

    public record Clearing(int x, int y, int z, int radius, int halfHeight, int fade) {
        public double strengthAt(int blockX, int blockY, int blockZ) {
            double dx = blockX - x, dy = (double) (blockY - y) * radius / halfHeight, dz = blockZ - z;
            double outside = Math.sqrt(dx * dx + dy * dy + dz * dz) - radius;
            if (outside <= 0.0) return 1.0;
            if (outside >= fade) return 0.0;
            double left = 1.0 - outside / fade;
            return left * left;
        }
    }

    public static void register(Source source) {
        SOURCES.add(source);
    }

    public static Clearing[] near(int blockX, int blockZ) {
        Clearing[] near = NONE;
        for (Source source : SOURCES) {
            Clearing clearing = source.nearest(blockX, blockZ);
            if (clearing == null || clearing.strengthAt(blockX, clearing.y, blockZ) == 0.0) continue;
            near = Arrays.copyOf(near, near.length + 1);
            near[near.length - 1] = clearing;
        }
        return near;
    }

    public static double strongest(Clearing[] near, int blockX, int blockY, int blockZ) {
        double strongest = 0.0;
        for (Clearing clearing : near) strongest = Math.max(strongest, clearing.strengthAt(blockX, blockY, blockZ));
        return strongest;
    }

    public static double strengthAt(int blockX, int blockY, int blockZ) {
        return strongest(near(blockX, blockZ), blockX, blockY, blockZ);
    }

    public static boolean isClear(int blockX, int blockY, int blockZ) {
        return strengthAt(blockX, blockY, blockZ) > 0.5;
    }
}
