package com.thebeyond.common.village;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/** Reach between huts as the hut goals move: walk with one-block steps, then teleport in from under 4 blocks away. */
public final class VillageReach {
    public static final byte PASS = 1, FLOOR = 2, BLOCKED = 3;
    static final int CAP = 40000;
    private static final int MAX_FLOORS = 64;
    // past this many cells the hut side searches too, so a hut cut off from a big island fails on its own small side
    private static final int BOTH_SIDES = 256;
    private static final int[][] D4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[] DY = {0, 1, -1};
    private static final int[][] SIDES = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
    private static final int[][] ENTRY;

    static {
        List<int[]> list = new ArrayList<>();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (dx * dx + dz * dz <= 15) list.add(new int[]{dx, dz});
            }
        }
        ENTRY = list.toArray(new int[0][]);
    }

    public interface Cells {
        byte cls(int x, int y, int z);

        boolean air(int x, int y, int z);
    }

    private final Cells cells;
    private final Long2ObjectOpenHashMap<byte[]> cubes = new Long2ObjectOpenHashMap<>();
    private long lastKey;
    private byte[] last;
    public int work;

    public VillageReach(Cells cells) {
        this.cells = cells;
    }

    public static int[] boxXZ(int[][] cols) {
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (int[] c : cols) {
            x0 = Math.min(x0, c[0]);
            z0 = Math.min(z0, c[2]);
            x1 = Math.max(x1, c[0]);
            z1 = Math.max(z1, c[2]);
        }
        return new int[]{x0 - 4, z0 - 4, x1 + 4, z1 + 4};
    }

    public boolean hasEnds(int[] col) {
        for (int[] d : D4) {
            for (int dy = -1; dy <= 1; dy++) {
                if (walk(col[0] + d[0], col[1] + dy, col[2] + d[1])) return true;
            }
        }
        return false;
    }

    /** Whether walkers starting beside any from-column enter one of the floors {x, y, z, ...}, searching the box of boxCols. */
    public boolean reaches(int[][] from, int[][] boxCols, int[] floors) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE, n = 1;
        for (int[] c : boxCols) {
            x0 = Math.min(x0, c[0]);
            y0 = Math.min(y0, c[1]);
            z0 = Math.min(z0, c[2]);
            x1 = Math.max(x1, c[0]);
            y1 = Math.max(y1, c[1]);
            z1 = Math.max(z1, c[2]);
            n = Math.max(n, Math.min(c[3], MAX_FLOORS));
        }
        Box box = new Box(x0 - 4, y0 - 12, z0 - 4, x1 + 4, y1 + 12 + n, z1 + 4);
        BitSet goal = new BitSet(box.volume);
        boolean any = false;
        for (int i = 0; i + 2 < floors.length; i += 3) any |= markEntry(box, goal, floors[i], floors[i + 1], floors[i + 2]);
        if (!any) return false;
        box.spread();
        int[] starts = new int[from.length * 12];
        int count = 0;
        for (int[] c : from) {
            for (int[] d : D4) {
                for (int dy = -1; dy <= 1; dy++) {
                    int x = c[0] + d[0], y = c[1] + dy, z = c[2] + d[1];
                    if (box.in(x, y, z) && walk(x, y, z)) starts[count++] = box.idx(x, y, z);
                }
            }
        }
        return search(box, starts, count, goal);
    }

    /** Marks the cells from which an enadrake enters the floor at hy: a hut 11 below to 9 above the feet. */
    private boolean markEntry(Box box, BitSet goal, int x, int hy, int z) {
        int tx = x, tz = z;
        if (!cells.air(x, hy + 1, z)) {
            for (int[] s : SIDES) {
                if (cells.air(x + s[0], hy, z + s[1]) && cells.air(x + s[0], hy + 1, z + s[1])) {
                    tx = x + s[0];
                    tz = z + s[1];
                    break;
                }
            }
        }
        work += 6;
        int lo = Math.max(box.y0, hy - 9), hi = Math.min(box.y1, hy + 11);
        if (lo > hi) return false;
        boolean any = false;
        for (int[] e : ENTRY) {
            int ex = tx + e[0], ez = tz + e[1];
            if (ex < box.x0 || ex > box.x1 || ez < box.z0 || ez > box.z1) continue;
            int col = box.col(ex, ez);
            box.dist[col] = 0;
            goal.set(col * box.sy + lo - box.y0, col * box.sy + hi - box.y0 + 1);
            any = true;
        }
        return any;
    }

    private boolean search(Box box, int[] starts, int count, BitSet goal) {
        BitSet ahead = new BitSet(box.volume);
        Frontier front = new Frontier(box.far + 1);
        int used = 0;
        for (int i = 0; i < count; i++) {
            int id = starts[i];
            if (ahead.get(id)) continue;
            ahead.set(id);
            used++;
            if (goal.get(id)) return finish(used, true);
            front.push(id, box.dist[id / box.sy]);
        }
        int seeded = used;
        BitSet behind = null;
        Frontier back = null;
        int[] next = new int[12];
        while (used < CAP) {
            if (back == null && used - seeded >= BOTH_SIDES) {
                behind = new BitSet(box.volume);
                back = new Frontier(1);
                // no walkable entry cell was walked into yet, or the forward side would have returned
                for (int id = goal.nextSetBit(0); id >= 0; id = goal.nextSetBit(id + 1)) {
                    if (!walk(box, id)) continue;
                    behind.set(id);
                    used++;
                    back.push(id, 0);
                }
            }
            if (front.isEmpty()) return finish(used, false);
            int k = expand(box, front.pop(), ahead, next);
            for (int i = 0; i < k; i++) {
                int id = next[i];
                ahead.set(id);
                used++;
                if (goal.get(id) || behind != null && behind.get(id)) return finish(used, true);
                front.push(id, box.dist[id / box.sy]);
            }
            if (back != null) {
                if (back.isEmpty()) return finish(used, false);
                k = expand(box, back.pop(), behind, next);
                for (int i = 0; i < k; i++) {
                    int id = next[i];
                    if (ahead.get(id)) return finish(used, true);
                    behind.set(id);
                    used++;
                    back.push(id, 0);
                }
            }
        }
        return finish(used, false);
    }

    private boolean finish(int used, boolean result) {
        work += used;
        return result;
    }

    /** The steps are symmetric, so the entry side walks them backwards unchanged. */
    private int expand(Box box, int id, BitSet seen, int[] out) {
        int py = id % box.sy + box.y0, col = id / box.sy;
        int pz = col % box.sz + box.z0, px = col / box.sz + box.x0;
        int k = 0;
        for (int[] d : D4) {
            for (int dy : DY) {
                int nx = px + d[0], ny = py + dy, nz = pz + d[1];
                if (!box.in(nx, ny, nz)) continue;
                int nid = box.idx(nx, ny, nz);
                if (seen.get(nid) || !walk(nx, ny, nz)) continue;
                if (dy == 1 && cls(px, py + 1, pz) != PASS) continue;
                if (dy == -1 && cls(nx, py, nz) != PASS) continue;
                out[k++] = nid;
            }
        }
        return k;
    }

    private boolean walk(Box box, int id) {
        int col = id / box.sy;
        return walk(col / box.sz + box.x0, id % box.sy + box.y0, col % box.sz + box.z0);
    }

    private boolean walk(int x, int y, int z) {
        return cls(x, y, z) == PASS && cls(x, y - 1, z) == FLOOR;
    }

    private byte cls(int x, int y, int z) {
        long key = ((long) (x >> 3) & 0xFFFFFFL) << 40 | ((long) (z >> 3) & 0xFFFFFFL) << 16 | ((y >> 3) & 0xFFFFL);
        byte[] cube = last;
        if (cube == null || key != lastKey) {
            cube = cubes.get(key);
            if (cube == null) {
                cube = new byte[512];
                cubes.put(key, cube);
            }
            last = cube;
            lastKey = key;
        }
        int i = (y & 7) << 6 | (z & 7) << 3 | (x & 7);
        byte b = cube[i];
        if (b == 0) {
            b = cells.cls(x, y, z);
            cube[i] = b;
            work++;
        }
        return b;
    }

    private static final class Box {
        final int x0, y0, z0, x1, y1, z1, sy, sz, volume;
        final int[] dist;
        int far;

        Box(int x0, int y0, int z0, int x1, int y1, int z1) {
            this.x0 = x0;
            this.y0 = y0;
            this.z0 = z0;
            this.x1 = x1;
            this.y1 = y1;
            this.z1 = z1;
            this.sy = y1 - y0 + 1;
            this.sz = z1 - z0 + 1;
            this.volume = (x1 - x0 + 1) * sz * sy;
            this.dist = new int[(x1 - x0 + 1) * sz];
            Arrays.fill(dist, Integer.MAX_VALUE);
        }

        boolean in(int x, int y, int z) {
            return x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1;
        }

        int col(int x, int z) {
            return (x - x0) * sz + (z - z0);
        }

        int idx(int x, int y, int z) {
            return col(x, z) * sy + (y - y0);
        }

        void spread() {
            int[] queue = new int[dist.length];
            int head = 0, tail = 0;
            for (int c = 0; c < dist.length; c++) {
                if (dist[c] == 0) queue[tail++] = c;
            }
            while (head < tail) {
                int c = queue[head++], d = dist[c] + 1, cz = c % sz;
                far = d - 1;
                if (cz > 0 && dist[c - 1] > d) {
                    dist[c - 1] = d;
                    queue[tail++] = c - 1;
                }
                if (cz < sz - 1 && dist[c + 1] > d) {
                    dist[c + 1] = d;
                    queue[tail++] = c + 1;
                }
                if (c >= sz && dist[c - sz] > d) {
                    dist[c - sz] = d;
                    queue[tail++] = c - sz;
                }
                if (c + sz < dist.length && dist[c + sz] > d) {
                    dist[c + sz] = d;
                    queue[tail++] = c + sz;
                }
            }
        }
    }

    private static final class Frontier {
        private final int[] head;
        private int[] cell = new int[256], next = new int[256];
        private int nodes, size, min;

        Frontier(int buckets) {
            head = new int[buckets];
            Arrays.fill(head, -1);
            min = buckets;
        }

        void push(int id, int bucket) {
            if (nodes == cell.length) {
                cell = Arrays.copyOf(cell, nodes * 2);
                next = Arrays.copyOf(next, nodes * 2);
            }
            cell[nodes] = id;
            next[nodes] = head[bucket];
            head[bucket] = nodes++;
            size++;
            if (bucket < min) min = bucket;
        }

        boolean isEmpty() {
            return size == 0;
        }

        int pop() {
            while (head[min] < 0) min++;
            int node = head[min];
            head[min] = next[node];
            size--;
            return cell[node];
        }
    }
}
