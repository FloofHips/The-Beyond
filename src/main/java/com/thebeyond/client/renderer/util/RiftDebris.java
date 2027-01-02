package com.thebeyond.client.renderer.util;

import com.thebeyond.common.entity.util.rift.RiftShape;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.util.Mth;

public final class RiftDebris {

    public static final int PIXELS_PER_BLOCK = 16;
    public static final int LEFT = 1;
    public static final int RIGHT = 2;
    public static final int BOTTOM = 4;
    public static final int TOP = 8;

    private static final int SHARDS = 10;
    private static final int MOTES = 18;
    private static final int SMEAR_EVERY = 3;
    private static final float FADE_SECONDS = 0.3F;
    private static final float REST = 0.15F;
    private static final float FIRST_STEP = 110.0F;
    private static final float THIRD = 1.0F / 3.0F;

    private final RiftShape shape;
    private final int seed;
    private final float ground;
    private final IntList rim = new IntArrayList();
    private int minX = Integer.MAX_VALUE;
    private int minY = Integer.MAX_VALUE;
    private int maxX;
    private int maxY;

    public RiftDebris(final RiftShape shape, final int seed, final boolean inAir) {
        this.shape = shape;
        this.seed = seed;
        this.ground = inAir ? Float.NEGATIVE_INFINITY : (float) shape.floor() / RiftShape.CELLS_PER_BLOCK;
        for (int y = 0; y < shape.height(); y++) {
            for (int x = 0; x < shape.width(); x++) {
                if (shape.stepAt(x, y) != 0 && (shape.stepAt(x - 1, y) == 0 || shape.stepAt(x + 1, y) == 0 || shape.stepAt(x, y + 1) == 0
                        || inAir && shape.stepAt(x, y - 1) == 0)) {
                    this.rim.add(y * shape.width() + x);
                    this.minX = Math.min(this.minX, x);
                    this.minY = Math.min(this.minY, y);
                    this.maxX = Math.max(this.maxX, x + 1);
                    this.maxY = Math.max(this.maxY, y + 1);
                }
            }
        }
    }

    @FunctionalInterface
    public interface ShardSink {
        void shard(float x, float y, float z, int columns, int rows, float wide, float tall,
                   float fromX, float fromY, boolean smear, int hue, int sides);
    }

    @FunctionalInterface
    public interface MoteSink {
        void mote(float x, float y, float z, float size);
    }

    public void shards(final float seconds, final float opening, final ShardSink out) {
        float present = SHARDS * grown(opening);
        for (int i = 0; i < present; i++) {
            this.shard(i, seconds, Math.min(1.0F, present - i), out);
        }
    }

    public void motes(final float seconds, final float opening, final MoteSink out) {
        float present = MOTES * grown(opening);
        for (int i = 0; i < present; i++) {
            this.mote(i, seconds, Math.min(1.0F, present - i), out);
        }
    }

    private static float grown(final float opening) {
        return Mth.clamp((opening - FIRST_STEP) / (RiftShape.LAST_STEP - FIRST_STEP), 0.0F, 1.0F);
    }

    private void mote(final int index, final float seconds, final float scale, final MoteSink out) {
        int own = Mth.murmurHash3Mixer(this.seed ^ 0x51ED270B * (index + 1));
        float cycle = 4.0F + 4.0F * roll(own, 0);
        float at = seconds / cycle + roll(own, 1);
        int turn = Mth.floor(at);
        float age = at - turn;
        int life = Mth.murmurHash3Mixer(own + turn);
        int cell = this.rim.getInt((int) (roll(life, 0) * this.rim.size()));
        float angle = Mth.TWO_PI * roll(life, 1);
        float reach = age * cycle * (0.08F + 0.12F * roll(life, 2));
        out.mote((cell % this.shape.width() + 0.5F) / RiftShape.CELLS_PER_BLOCK + Mth.cos(angle) * reach + 0.06F * Mth.sin(1.3F * seconds + index),
                (cell / this.shape.width() + 0.5F) / RiftShape.CELLS_PER_BLOCK + Mth.sin(angle) * reach * 0.6F + 0.10F * age * cycle,
                (roll(life, 3) - 0.5F) * (0.6F + 1.6F * age),
                (0.05F + 0.05F * roll(life, 4)) * Mth.sin(Mth.PI * age) * scale);
    }

    private void shard(final int index, final float seconds, final float scale, final ShardSink out) {
        int own = Mth.murmurHash3Mixer(this.seed + 0x9E3779B9 * (index + 1));
        float cycle = 5.0F + 4.0F * roll(own, 0);
        float at = seconds / cycle + roll(own, 1);
        int turn = Mth.floor(at);
        float age = (at - turn) * cycle;
        float left = cycle * (1.0F - REST) - age;
        if (left <= 0.0F) {
            return;
        }
        int life = Mth.murmurHash3Mixer(own + turn);
        boolean smear = index % SMEAR_EVERY == 0;
        int cell = this.rim.getInt((int) (roll(life, 0) * this.rim.size()));
        float x = (cell % this.shape.width() + 0.5F) / RiftShape.CELLS_PER_BLOCK;
        float y = (cell / this.shape.width() + 0.5F) / RiftShape.CELLS_PER_BLOCK;
        float outX = x - 0.5F * this.shape.width() / RiftShape.CELLS_PER_BLOCK;
        float outY = y - 0.5F * this.shape.height() / RiftShape.CELLS_PER_BLOCK;
        float length = Math.max(0.25F, Mth.sqrt(outX * outX + outY * outY));
        outX /= length;
        outY /= length;

        float reach = smear ? 0.2F + 0.5F * roll(life, 1) : 0.15F + 1.1F * roll(life, 1);
        int columns = pixels(smear ? 6 : 4, smear ? 16 : 14, roll(life, 2));
        int rows = pixels(smear ? 18 : 2, smear ? 44 : 7, roll(life, 3));
        float depth = 0.12F + 0.9F * roll(life, 4);
        float shardX = x + outX * reach;
        float restY = y + outY * reach * 0.6F;
        float shardY = restY + 0.05F * Mth.sin(0.8F * seconds + Mth.TWO_PI * roll(own, 2));
        shardY = Math.max(shardY, this.ground + 0.5F * rows / PIXELS_PER_BLOCK);

        float fromX = smear ? -outX * (reach + 0.7F) : side(roll(life, 5)) * (0.6F + 1.4F * roll(life, 6));
        float fromY = smear ? -outY * (reach + 0.7F) : side(roll(life, 7)) * (0.2F + 0.9F * roll(life, 8));
        out.shard(shardX, shardY, roll(life, 9) < 0.5F ? -depth : depth, columns, rows,
                scale * Mth.clamp(age / FADE_SECONDS, 0.0F, 1.0F), scale * Mth.clamp(left / FADE_SECONDS, 0.0F, 1.0F),
                shardX + fromX, shardY + fromY, smear, life & 15, this.sides(shardX, restY));
    }

    private int sides(final float x, final float y) {
        float across = Mth.inverseLerp(x * RiftShape.CELLS_PER_BLOCK, this.minX, this.maxX);
        float up = Mth.inverseLerp(y * RiftShape.CELLS_PER_BLOCK, this.minY, this.maxY);
        return (across < THIRD ? LEFT : across > 1.0F - THIRD ? RIGHT : 0) | (up < THIRD ? BOTTOM : up > 1.0F - THIRD ? TOP : 0);
    }

    private static int pixels(final int least, final int most, final float roll) {
        return least + (int) (roll * (most - least + 1));
    }

    private static float side(final float roll) {
        return roll < 0.5F ? -1.0F : 1.0F;
    }

    private static float roll(final int hash, final int nth) {
        return (Mth.murmurHash3Mixer(hash + nth * 0x6C8E9CF5) >>> 8) * 0x1.0p-24F;
    }
}
