package com.thebeyond.common.entity.util.rift;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.Util;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

public final class RiftShapeFactory {

    public static final int MIN_COLUMNS = 5;
    public static final int MAX_COLUMNS = 9;
    public static final int MIN_ROWS = 4;
    public static final int MAX_ROWS = 7;
    public static final int MARGIN = 1;

    private static final int CELLS = RiftShape.CELLS_PER_BLOCK;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] LOOSE_PIECES = {{0, 0}, {0, 0}, {0, 0, 0, 1}, {0, 0, 1, 0}, {0, 0, 1, 0, 0, 1, 1, 1},
            {0, 0, 0, 1, 1, 1, 1, 2}, {1, 0, 1, 1, 0, 1, 0, 2}, {0, 0, 1, 0, 1, 1, 2, 1}, {0, 1, 1, 1, 1, 0, 2, 0}};

    private static final int SURE_LIMBS = 2;
    private static final float LIMB_DROP_CHANCE = 0.35F;
    private static final float SUB_LIMB_CHANCE = 0.45F;
    private static final float LIMB_FALLOFF = 0.7F;
    private static final float FILL_CHANCE = 0.6F;
    private static final float CORNER_CHANCE = 0.4F;
    private static final float TRIM_CHANCE = 0.45F;
    private static final float CRACK_TURN_CHANCE = 0.6F;
    private static final float CRACK_FORK_CHANCE = 0.5F;
    private static final int CRACK_MIN_LENGTH = 4;
    private static final int CRACK_LENGTH_SPREAD = 7;
    private static final int LAST_BODY_STEP = 215;

    private RiftShapeFactory() {
    }

    public static RiftShape create(final int seed, final int wantedColumns, final int wantedRows) {
        RandomSource random = RandomSource.create(HashCommon.mix((long) seed));
        int rolledColumns = Mth.nextInt(random, MIN_COLUMNS, MAX_COLUMNS);
        int rolledRows = Mth.nextInt(random, MIN_ROWS, MAX_ROWS);
        Grid blocks = new Grid(wantedColumns > 0 ? wantedColumns : rolledColumns, wantedRows > 0 ? wantedRows : rolledRows);
        growCore(random, blocks);
        scatter(random, blocks);

        Grid cells = refine(random, blocks);
        cells.dropLoose();
        int floor = cells.lowestRow();
        crack(random, cells);
        byte[] steps = openingOrder(random, cells);
        shatter(random, cells, steps);
        return new RiftShape(cells.width, cells.height, floor, steps);
    }

    private static void growCore(final RandomSource random, final Grid blocks) {
        int coreWidth = Math.min(blocks.width, 2 + random.nextInt(2));
        int coreHeight = Math.min(blocks.height, 2 + random.nextInt(2));
        int left = (blocks.width - coreWidth + random.nextInt(2)) / 2;
        int bottom = (blocks.height - coreHeight + random.nextInt(2)) / 2;
        for (int y = bottom; y < bottom + coreHeight; y++) {
            for (int x = left; x < left + coreWidth; x++) {
                blocks.set(x, y);
            }
        }
        List<int[]> sides = Util.toShuffledList(Arrays.stream(SIDES), random);
        for (int i = 0; i < sides.size(); i++) {
            int[] side = sides.get(i);
            boolean sure = i < SURE_LIMBS;
            if (!sure && random.nextFloat() < LIMB_DROP_CHANCE) {
                continue;
            }
            int x = side[0] == 0 ? left + random.nextInt(coreWidth) : side[0] > 0 ? left + coreWidth - 1 : left;
            int y = side[1] == 0 ? bottom + random.nextInt(coreHeight) : side[1] > 0 ? bottom + coreHeight - 1 : bottom;
            growLimb(random, blocks, x, y, side, sure, true);
        }
    }

    private static void growLimb(final RandomSource random, final Grid blocks, final int fromX, final int fromY,
                                 final int[] side, final boolean sure, final boolean mayBranch) {
        int x = fromX;
        int y = fromY;
        while (blocks.contains(x + side[0], y + side[1]) && (sure && x == fromX && y == fromY
                || random.nextFloat() > LIMB_FALLOFF * Mth.square(blocks.distance(x + side[0], y + side[1])))) {
            x += side[0];
            y += side[1];
            blocks.set(x, y);
        }
        if (mayBranch && random.nextFloat() < SUB_LIMB_CHANCE) {
            int turn = random.nextBoolean() ? 1 : -1;
            growLimb(random, blocks, x, y, new int[]{side[1] * turn, side[0] * turn}, false, false);
        }
    }

    private static void scatter(final RandomSource random, final Grid blocks) {
        List<int[]> outward = new ArrayList<>();
        for (int y = 0; y < blocks.height; y++) {
            for (int x = 0; x < blocks.width; x++) {
                outward.add(new int[]{x, y});
            }
        }
        outward.sort(Comparator.comparingDouble(at -> blocks.distance(at[0], at[1])));
        for (int[] at : outward) {
            float chance = Math.max(0.0F, 1.0F - blocks.distance(at[0], at[1]));
            float roll = random.nextFloat();
            if (blocks.touchesSide(at[0], at[1]) ? roll < chance * FILL_CHANCE
                    : blocks.touchesCorner(at[0], at[1]) && roll < chance * CORNER_CHANCE) {
                blocks.set(at[0], at[1]);
            }
        }
    }

    private static Grid refine(final RandomSource random, final Grid blocks) {
        Grid cells = new Grid((blocks.width + 2 * MARGIN) * CELLS, (blocks.height + 2 * MARGIN) * CELLS);
        for (int y = 0; y < blocks.height; y++) {
            for (int x = 0; x < blocks.width; x++) {
                if (!blocks.get(x, y)) {
                    continue;
                }
                int minX = 0;
                int minY = 0;
                int maxX = CELLS;
                int maxY = CELLS;
                int[] root = blocks.onlySide(x, y);
                if (root != null && random.nextFloat() < TRIM_CHANCE) {
                    int cut = 1 + random.nextInt(CELLS / 2);
                    boolean low = random.nextBoolean();
                    if (root[0] != 0) {
                        minY = low ? cut : 0;
                        maxY = low ? CELLS : CELLS - cut;
                    } else {
                        minX = low ? cut : 0;
                        maxX = low ? CELLS : CELLS - cut;
                    }
                }
                for (int cy = minY; cy < maxY; cy++) {
                    for (int cx = minX; cx < maxX; cx++) {
                        cells.set((x + MARGIN) * CELLS + cx, (y + MARGIN) * CELLS + cy);
                    }
                }
            }
        }
        return cells;
    }

    private static void crack(final RandomSource random, final Grid cells) {
        int cracks = 4 + random.nextInt(4);
        for (int attempt = 0; attempt < 300 && cracks > 0; attempt++) {
            int x = random.nextInt(cells.width);
            int y = random.nextInt(cells.height);
            int[] side = SIDES[random.nextInt(SIDES.length)];
            if (cells.get(x, y) && random.nextFloat() < cells.distance(x, y)
                    && growCrack(random, cells, x, y, side, random.nextBoolean() ? 1 : -1, true)) {
                cracks--;
            }
        }
    }

    private static boolean growCrack(final RandomSource random, final Grid cells, final int fromX, final int fromY,
                                     final int[] side, final int turn, final boolean trunk) {
        int x = fromX;
        int y = fromY;
        int length = CRACK_MIN_LENGTH + random.nextInt(CRACK_LENGTH_SPREAD);
        List<int[]> path = new ArrayList<>();
        boolean sideways = trunk;
        while (path.size() < length) {
            sideways = !sideways && (path.isEmpty() || random.nextFloat() < CRACK_TURN_CHANCE);
            int nextX = x + (sideways ? side[1] * turn : side[0]);
            int nextY = y + (sideways ? side[0] * turn : side[1]);
            if (!cells.inside(nextX, nextY) || cells.get(nextX, nextY) || cells.touchesOther(nextX, nextY, x, y)) {
                break;
            }
            cells.set(nextX, nextY);
            path.add(new int[]{nextX, nextY});
            x = nextX;
            y = nextY;
        }
        if (path.size() < CRACK_MIN_LENGTH - 1) {
            path.forEach(at -> cells.clear(at[0], at[1]));
            return false;
        }
        if (trunk && random.nextFloat() < CRACK_FORK_CHANCE) {
            int[] fork = path.get(path.size() / 2);
            growCrack(random, cells, fork[0], fork[1], side, -turn, false);
        }
        return true;
    }

    private static void shatter(final RandomSource random, final Grid cells, final byte[] steps) {
        int pieces = 3 + random.nextInt(4);
        for (int attempt = 0; attempt < 200 && pieces > 0; attempt++) {
            int[] piece = LOOSE_PIECES[random.nextInt(LOOSE_PIECES.length)];
            int x = random.nextInt(cells.width);
            int y = random.nextInt(cells.height);
            if (!cells.near(x, y, 3) || !fits(cells, piece, x, y)) {
                continue;
            }
            byte step = (byte) Mth.nextInt(random, LAST_BODY_STEP + 1, RiftShape.LAST_STEP);
            for (int i = 0; i < piece.length; i += 2) {
                cells.set(x + piece[i], y + piece[i + 1]);
                steps[(y + piece[i + 1]) * cells.width + x + piece[i]] = step;
            }
            pieces--;
        }
    }

    private static boolean fits(final Grid cells, final int[] piece, final int x, final int y) {
        for (int i = 0; i < piece.length; i += 2) {
            if (!cells.inside(x + piece[i], y + piece[i + 1]) || cells.near(x + piece[i], y + piece[i + 1], 1)) {
                return false;
            }
        }
        return true;
    }

    private static byte[] openingOrder(final RandomSource random, final Grid cells) {
        float[] reach = new float[cells.open.length];
        Arrays.fill(reach, Float.POSITIVE_INFINITY);
        PriorityQueue<Integer> front = new PriorityQueue<>(Comparator.comparingDouble(at -> reach[at]));
        int start = cells.nearestToCentre();
        reach[start] = 0.0F;
        front.add(start);
        float furthest = 1.0F;
        while (!front.isEmpty()) {
            int at = front.poll();
            furthest = Math.max(furthest, reach[at]);
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int x = at % cells.width + dx;
                    int y = at / cells.width + dy;
                    int next = y * cells.width + x;
                    if (!cells.get(x, y) || reach[next] != Float.POSITIVE_INFINITY) {
                        continue;
                    }
                    reach[next] = reach[at] + 0.6F + random.nextFloat() * 0.8F;
                    front.add(next);
                }
            }
        }
        byte[] steps = new byte[cells.open.length];
        for (int at = 0; at < steps.length; at++) {
            if (cells.open[at]) {
                steps[at] = (byte) (1 + Math.round(reach[at] / furthest * (LAST_BODY_STEP - 1)));
            }
        }
        return steps;
    }

    private static final class Grid {
        final int width;
        final int height;
        final boolean[] open;

        Grid(final int width, final int height) {
            this.width = width;
            this.height = height;
            this.open = new boolean[width * height];
        }

        boolean contains(final int x, final int y) {
            return x >= 0 && y >= 0 && x < this.width && y < this.height;
        }

        boolean inside(final int x, final int y) {
            return x > 0 && y > 0 && x < this.width - 1 && y < this.height - 1;
        }

        boolean get(final int x, final int y) {
            return this.contains(x, y) && this.open[y * this.width + x];
        }

        void set(final int x, final int y) {
            this.open[y * this.width + x] = true;
        }

        void clear(final int x, final int y) {
            this.open[y * this.width + x] = false;
        }

        boolean touchesOther(final int x, final int y, final int fromX, final int fromY) {
            for (int[] side : SIDES) {
                int nextX = x + side[0];
                int nextY = y + side[1];
                if ((nextX != fromX || nextY != fromY) && this.get(nextX, nextY)) {
                    return true;
                }
            }
            return false;
        }

        float distance(final int x, final int y) {
            float dx = (2 * x + 1 - this.width) / (float) this.width;
            float dy = (2 * y + 1 - this.height) / (float) this.height;
            return Mth.sqrt(dx * dx + dy * dy);
        }

        void dropLoose() {
            boolean[] held = new boolean[this.open.length];
            IntArrayList front = new IntArrayList();
            front.push(this.nearestToCentre());
            held[front.topInt()] = true;
            while (!front.isEmpty()) {
                int at = front.popInt();
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int x = at % this.width + dx;
                        int y = at / this.width + dy;
                        if (this.get(x, y) && !held[y * this.width + x]) {
                            held[y * this.width + x] = true;
                            front.push(y * this.width + x);
                        }
                    }
                }
            }
            System.arraycopy(held, 0, this.open, 0, held.length);
        }

        int lowestRow() {
            int first = 0;
            while (!this.open[first]) {
                first++;
            }
            return first / this.width;
        }

        int sidesOpen(final int x, final int y) {
            int count = 0;
            for (int[] side : SIDES) {
                if (this.get(x + side[0], y + side[1])) {
                    count++;
                }
            }
            return count;
        }

        boolean touchesSide(final int x, final int y) {
            return this.sidesOpen(x, y) > 0;
        }

        boolean touchesCorner(final int x, final int y) {
            return this.get(x - 1, y - 1) || this.get(x + 1, y - 1) || this.get(x - 1, y + 1) || this.get(x + 1, y + 1);
        }

        int[] onlySide(final int x, final int y) {
            int[] found = null;
            for (int[] side : SIDES) {
                if (this.get(x + side[0], y + side[1])) {
                    if (found != null) {
                        return null;
                    }
                    found = side;
                }
            }
            return found;
        }

        boolean near(final int x, final int y, final int range) {
            for (int dy = -range; dy <= range; dy++) {
                for (int dx = -range; dx <= range; dx++) {
                    if (this.get(x + dx, y + dy)) {
                        return true;
                    }
                }
            }
            return false;
        }

        int nearestToCentre() {
            int best = -1;
            for (int at = 0; at < this.open.length; at++) {
                if (this.open[at] && (best < 0 || this.distance(at % this.width, at / this.width)
                        < this.distance(best % this.width, best / this.width))) {
                    best = at;
                }
            }
            return best;
        }
    }
}
