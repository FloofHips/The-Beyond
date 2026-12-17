package com.thebeyond.common.village;

import com.thebeyond.TheBeyond;
import com.thebeyond.api.compat.BeyondCompatHooks;
import com.thebeyond.common.block.EnadrakeHutBlock;
import com.thebeyond.common.block.blockentities.EnadrakeHutBlockEntity;
import com.thebeyond.common.entity.EnadrakeEntity;
import com.thebeyond.common.registry.BeyondBlocks;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Village state of one hut: it joins the village that reaches it, and villages that reach each other in contact merge. */
public final class EnadrakeHutVillage {
    public static final byte LEGACY = 0, EVAL = 1, CONTACT = 2, SETTLED = 3;
    private static final long NONE = EnadrakeVillages.NONE;
    private static final int CONTACT_H = 5, CONTACT_V = 10;
    private static final int JOIN_H = 15, JOIN_V = 10;
    private static final long RECHECK = 24000;
    private static final boolean TRACE = Boolean.getBoolean("thebeyond.traceVillages");
    private static final int[][] RING;
    private static int failures;

    static {
        Set<Long> seen = new HashSet<>();
        List<int[]> ring = new ArrayList<>();
        for (int r = 2; r <= 5; r++) {
            for (int n = r; n < 2 * r; n++) {
                for (int i = 0; i < n; i++) {
                    double angle = (2 * Math.PI * i) / n;
                    int dx = (int) Math.round(Math.cos(angle) * r), dz = (int) Math.round(Math.sin(angle) * r);
                    if (seen.add(ChunkPos.asLong(dx, dz))) ring.add(new int[]{dx, dz});
                }
            }
        }
        RING = ring.toArray(new int[0][]);
    }

    private byte state = EVAL;
    private long id = NONE;
    private long preferred = NONE;
    private long recheck;
    private long at = NONE;
    private int wait = -1;
    private byte grounded;
    private boolean retried;

    public void load(CompoundTag tag) {
        state = tag.contains("Village", Tag.TAG_BYTE) ? tag.getByte("Village") : LEGACY;
        if (state < LEGACY || state > SETTLED) state = EVAL;
        id = tag.contains("VillageId", Tag.TAG_LONG) ? tag.getLong("VillageId") : NONE;
        preferred = tag.contains("VillagePreferred", Tag.TAG_LONG) ? tag.getLong("VillagePreferred") : NONE;
        recheck = tag.getLong("VillageRecheck");
        at = tag.contains("VillageAt", Tag.TAG_LONG) ? tag.getLong("VillageAt") : NONE;
    }

    public void save(CompoundTag tag) {
        tag.putByte("Village", state);
        if (id != NONE) tag.putLong("VillageId", id);
        if (preferred != NONE) tag.putLong("VillagePreferred", preferred);
        if (recheck != 0) tag.putLong("VillageRecheck", recheck);
        if (at != NONE) tag.putLong("VillageAt", at);
    }

    public void setNative(long seed) {
        state = CONTACT;
        id = seed;
    }

    public void reset() {
        state = EVAL;
        id = NONE;
        preferred = NONE;
        recheck = 0;
        wait = -1;
    }

    public boolean known() {
        return state == SETTLED || state == CONTACT;
    }

    public boolean villageless() {
        return state == SETTLED && id == NONE;
    }

    public long village(EnadrakeVillages reg) {
        return known() ? reg.resolve(id) : NONE;
    }

    /** Huts on a Sable sub-level live in plot space, out of any village. */
    public boolean isGrounded(ServerLevel level, BlockPos pos) {
        if (grounded == 0) grounded = BeyondCompatHooks.visibleOnly(level, pos) != null ? (byte) 2 : (byte) 1;
        return grounded == 1;
    }

    public void tick(ServerLevel level, BlockPos pos, EnadrakeHutBlockEntity be) {
        if (!isGrounded(level, pos)) return;
        try {
            work(level, pos, be);
        } catch (RuntimeException e) {
            state = SETTLED;
            recheck = 0;
            if (failures++ == 0) TheBeyond.LOGGER.warn("Enadrake hut at {} stopped its village work after an error", pos, e);
            else if (failures % 100 == 0) TheBeyond.LOGGER.warn("Enadrake huts stopped their village work after an error {} times", failures);
        }
    }

    private void work(ServerLevel level, BlockPos pos, EnadrakeHutBlockEntity be) {
        long now = level.getGameTime();
        boolean beat = Math.floorMod(now + pos.hashCode(), 100) == 0;
        if (wait >= 0 && !beat && state == SETTLED) return;
        EnadrakeVillages reg = EnadrakeVillages.get(level);
        if (wait < 0) {
            // a hut copied with its data (clone, structure) while the original still stands starts over
            if (at != NONE && at != pos.asLong() && id != NONE && reg.hutVillage(at) == reg.resolve(id)) reset();
            at = pos.asLong();
            if (state != LEGACY && id != NONE) reg.addHut(id, pos.asLong());
            wait = state == LEGACY ? 40 + level.random.nextInt(20) : state == SETTLED ? 0 : 20 + level.random.nextInt(20);
        }
        if (beat) heartbeat(level, pos, be, reg, now);
        if (state == SETTLED) return;
        if (wait > 0) {
            wait--;
            return;
        }
        if (!reg.budget(now)) {
            wait = 5 + level.random.nextInt(15);
            return;
        }
        byte was = state;
        long start = System.nanoTime();
        boolean done = switch (state) {
            case LEGACY -> legacy(level, pos, be, reg);
            case EVAL -> eval(level, pos, be, reg);
            default -> contact(level, pos, be, reg, now);
        };
        long took = System.nanoTime() - start;
        reg.spend(took);
        if (!done) wait = 100;
        if (TRACE) {
            TheBeyond.LOGGER.info("[villages] hut {} step {} -> {} village {} done {} in {} us",
                    pos.toShortString(), was, state, id, done, took / 1000);
        }
    }

    private void heartbeat(ServerLevel level, BlockPos pos, EnadrakeHutBlockEntity be, EnadrakeVillages reg, long now) {
        long v = village(reg);
        if (v != NONE) {
            if (v != id) {
                id = v;
                be.setChanged();
            }
            if (reg.hutVillage(pos.asLong()) != v) reg.addHut(v, pos.asLong());
            if (reg.beat(v, now, u -> level.getEntity(u) != null)) validate(level, reg, v);
        }
        CompoundTag occupant = be.getOccupant();
        if (v != NONE && occupant.hasUUID("UUID") && occupant.contains(EnadrakeEntity.VILLAGE_TAG, Tag.TAG_LONG)
                && reg.resolve(occupant.getLong(EnadrakeEntity.VILLAGE_TAG)) == v) {
            reg.addResident(v, occupant.getUUID("UUID"));
        }
        if (state == SETTLED && recheck != 0 && now >= recheck) {
            state = CONTACT;
            recheck = 0;
            wait = level.random.nextInt(20);
            be.setChanged();
        }
    }

    private static void validate(ServerLevel level, EnadrakeVillages reg, long v) {
        long h = reg.nextHut(v);
        if (h != NONE) {
            BlockPos p = BlockPos.of(h);
            LevelChunk chunk = level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
            if (chunk != null) {
                BlockEntity e = chunk.getBlockEntities().get(p);
                long hv = e instanceof EnadrakeHutBlockEntity hut ? hut.village.village(reg) : NONE;
                if (hv == NONE) reg.removeHut(h);
                else if (hv != v) reg.addHut(hv, h);
            }
        }
        long s = reg.nextSprout(v);
        if (s != NONE) {
            BlockPos p = BlockPos.of(s);
            LevelChunk chunk = level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
            if (chunk != null && !chunk.getBlockState(p).is(BeyondBlocks.OBIROOT_SPROUT.get())) reg.removeSprout(s);
        }
    }

    /** Huts saved before villages existed: a stack in the ring of exactly one totem seed belongs to that seed's village. */
    private boolean legacy(ServerLevel level, BlockPos pos, EnadrakeHutBlockEntity be, EnadrakeVillages reg) {
        Column col = Column.at(level, pos);
        if (col == null) return false;
        List<BlockPos> seeds = ringSeeds(level, col);
        if (seeds == null) return false;
        long chosen = NONE;
        if (seeds.size() == 1) {
            chosen = seeds.get(0).asLong();
        } else if (seeds.size() > 1) {
            if (!retried) {
                // wait once so that stacks with only one seed in their ring register first
                retried = true;
                wait = 60 + level.random.nextInt(40);
                return true;
            }
            seeds.sort(Comparator.comparingInt(s -> chebyshev(s.getX(), s.getZ(), col.x, col.z)));
            int[] floors = col.floors(f -> f.village.state == LEGACY);
            int[][] all = new int[seeds.size() + 1][];
            for (int i = 0; i < seeds.size(); i++) {
                BlockPos s = seeds.get(i);
                all[i] = new int[]{s.getX(), s.getY() + 1, s.getZ(), 1};
            }
            int[] stack = all[seeds.size()] = col.arr();
            ChunkCells cells = new ChunkCells(level, VillageReach.boxXZ(all));
            VillageReach reach = new VillageReach(cells);
            for (int i = 0; i < seeds.size(); i++) {
                boolean ok = reach.reaches(new int[][]{all[i]}, new int[][]{all[i], stack}, floors);
                if (cells.incomplete) break;
                if (ok) {
                    chosen = seeds.get(i).asLong();
                    break;
                }
            }
            if (cells.incomplete) return false;
        }
        for (EnadrakeHutBlockEntity f : col.floors) {
            if (f.village.state != LEGACY) continue;
            if (chosen != NONE) {
                f.village.join(f, reg, chosen);
            } else {
                toEval(f, level.random.nextInt(20));
            }
        }
        return true;
    }

    private static List<BlockPos> ringSeeds(ServerLevel level, Column col) {
        Block seed = BeyondBlocks.ENATIOUS_TOTEM_SEED.get();
        List<BlockPos> out = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int[] o : RING) {
            int sx = col.x - o[0], sz = col.z - o[1];
            LevelChunk chunk = level.getChunkSource().getChunkNow(sx >> 4, sz >> 4);
            if (chunk == null) return null;
            // the feature puts the stack base 2 below to 7 above the seed
            for (int sy = col.base - 7; sy <= col.base + 2; sy++) {
                if (chunk.getBlockState(m.set(sx, sy, sz)).is(seed)) out.add(m.immutable());
            }
        }
        return out;
    }

    private boolean eval(ServerLevel level, BlockPos pos, EnadrakeHutBlockEntity be, EnadrakeVillages reg) {
        long pref = reg.resolve(preferred);
        if (pref != NONE && level.getBlockEntity(pos.below()) instanceof EnadrakeHutBlockEntity below && below.village.village(reg) == pref) {
            joinCovered(level, pos, be, reg, pref);
            return true;
        }
        Scan scan = new Scan(level, pos.getX() - JOIN_H, pos.getZ() - JOIN_H, pos.getX() + JOIN_H, pos.getZ() + JOIN_H);
        Long2ObjectLinkedOpenHashMap<List<Column>> byVillage = new Long2ObjectLinkedOpenHashMap<>();
        scan.columns.sort(Comparator.comparingInt(c -> chebyshev(c.x, c.z, pos.getX(), pos.getZ())));
        if (pref != NONE) byVillage.put(pref, new ArrayList<>());
        groupByVillage(byVillage, scan.columns, reg, f -> Math.abs(f.getBlockPos().getY() - pos.getY()) <= JOIN_V,
                NONE, Integer.MAX_VALUE);
        int[] self = {pos.getX(), pos.getY(), pos.getZ(), 1};
        int[] target = {pos.getX(), pos.getY(), pos.getZ()};
        ChunkCells cells = new ChunkCells(level, VillageReach.boxXZ(new int[][]{
                {pos.getX() - JOIN_H, 0, pos.getZ() - JOIN_H}, {pos.getX() + JOIN_H, 0, pos.getZ() + JOIN_H}}));
        VillageReach reach = new VillageReach(cells);
        for (Long2ObjectLinkedOpenHashMap.Entry<List<Column>> e : byVillage.long2ObjectEntrySet()) {
            List<Column> cols = e.getValue();
            if (cols.isEmpty()) continue;
            int[][] from = new int[cols.size()][];
            int[][] box = new int[cols.size() + 1][];
            for (int i = 0; i < cols.size(); i++) from[i] = box[i] = cols.get(i).arr();
            box[cols.size()] = self;
            boolean ok = reach.reaches(from, box, target);
            if (cells.incomplete) return false;
            if (ok) {
                joinCovered(level, pos, be, reg, e.getLongKey());
                return true;
            }
        }
        state = SETTLED;
        id = NONE;
        preferred = NONE;
        be.setChanged();
        return true;
    }

    private void join(EnadrakeHutBlockEntity be, EnadrakeVillages reg, long v) {
        preferred = NONE;
        enterContact(be, reg, reg.resolve(v), 0);
    }

    private void joinCovered(ServerLevel level, BlockPos pos, EnadrakeHutBlockEntity be, EnadrakeVillages reg, long v) {
        join(be, reg, v);
        Column col = Column.at(level, pos);
        if (col != null) SeedCover.cover(level, reg, id, col.x, col.base, col.z);
    }

    private void enterContact(EnadrakeHutBlockEntity be, EnadrakeVillages reg, long v, int wait) {
        id = v;
        state = CONTACT;
        recheck = 0;
        this.wait = wait;
        reg.addHut(id, be.getBlockPos().asLong());
        adopt(be, reg, id);
        be.setChanged();
    }

    private static void toEval(EnadrakeHutBlockEntity f, int wait) {
        f.village.state = EVAL;
        f.village.wait = wait;
        f.setChanged();
    }

    private static void adopt(EnadrakeHutBlockEntity be, EnadrakeVillages reg, long v) {
        CompoundTag occupant = be.getOccupant();
        if (occupant.isEmpty() || !occupant.hasUUID("UUID")) return;
        long ov = occupant.contains(EnadrakeEntity.VILLAGE_TAG, Tag.TAG_LONG) ? occupant.getLong(EnadrakeEntity.VILLAGE_TAG) : NONE;
        if (ov != NONE && reg.exists(ov)) return;
        occupant.putLong(EnadrakeEntity.VILLAGE_TAG, v);
        reg.addResident(v, occupant.getUUID("UUID"));
    }

    private boolean contact(ServerLevel level, BlockPos pos, EnadrakeHutBlockEntity be, EnadrakeVillages reg, long now) {
        long a = village(reg);
        Scan scan = a == NONE ? null : new Scan(level, pos.getX() - JOIN_H, pos.getZ() - JOIN_H, pos.getX() + JOIN_H, pos.getZ() + JOIN_H);
        Column c = scan == null ? null : scan.columnOf(pos);
        if (c == null) {
            state = SETTLED;
            be.setChanged();
            return true;
        }
        Merge merge = mergeReachable(level, pos, reg, c, a, otherVillagesNear(scan, c, reg, a));
        if (merge == null) return false;
        a = reg.resolve(merge.village());
        reevaluateVillageless(level, scan, c);
        settle(c, reg, a, merge.refused() ? now + RECHECK : 0);
        return true;
    }

    private record Merge(long village, boolean refused) {}

    private static Long2ObjectLinkedOpenHashMap<List<Column>> otherVillagesNear(
            Scan scan, Column c, EnadrakeVillages reg, long a) {
        List<Column> near = new ArrayList<>();
        for (Column d : scan.columns) {
            if (d == c || chebyshev(d.x, d.z, c.x, c.z) > CONTACT_H || Math.abs(d.base - c.base) > CONTACT_V) continue;
            near.add(d);
        }
        near.sort(nearest(c));
        Long2ObjectLinkedOpenHashMap<List<Column>> others = new Long2ObjectLinkedOpenHashMap<>();
        groupByVillage(others, near, reg, f -> true, a, 4);
        return others;
    }

    private static Merge mergeReachable(ServerLevel level, BlockPos pos, EnadrakeVillages reg, Column c, long a,
                                        Long2ObjectLinkedOpenHashMap<List<Column>> others) {
        if (others.isEmpty()) return new Merge(a, false);
        boolean refused = false;
        ChunkCells cells = new ChunkCells(level, new int[]{c.x - CONTACT_H - 4, c.z - CONTACT_H - 4, c.x + CONTACT_H + 4, c.z + CONTACT_H + 4});
        VillageReach reach = new VillageReach(cells);
        int[] ca = c.arr();
        Boolean ends = null;
        for (Long2ObjectLinkedOpenHashMap.Entry<List<Column>> e : others.long2ObjectEntrySet()) {
            final long va = reg.resolve(a), vb = reg.resolve(e.getLongKey());
            if (vb == va) continue;
            a = va;
            boolean ab = false, ba = false;
            int[] fa = c.floors(f -> f.village.village(reg) == va);
            for (Column d : e.getValue()) {
                if (ends == null) ends = reach.hasEnds(ca);
                int[] da = d.arr();
                if (!ends || !reach.hasEnds(da)) continue;
                int[][] pair = {ca, da};
                if (!ab) ab = reach.reaches(new int[][]{ca}, pair, d.floors(f -> f.village.village(reg) == vb));
                if (!ba) ba = reach.reaches(new int[][]{da}, pair, fa);
                if (ab && ba) break;
            }
            if (cells.incomplete) return null;
            if (ab && ba) {
                a = reg.merge(a, vb);
                if (TRACE) TheBeyond.LOGGER.info("[villages] merged {} and {} into {} at {}", vb, va, a, pos.toShortString());
            } else {
                refused = true;
            }
        }
        return new Merge(a, refused);
    }

    private static void reevaluateVillageless(ServerLevel level, Scan scan, Column c) {
        // otherwise the result would depend on which hut came first
        List<Column> again = new ArrayList<>();
        for (Column d : scan.columns) {
            if (chebyshev(d.x, d.z, c.x, c.z) > JOIN_H) continue;
            for (EnadrakeHutBlockEntity f : d.floors) {
                if (villagelessNear(f, c)) {
                    again.add(d);
                    break;
                }
            }
        }
        again.sort(nearest(c));
        for (Column d : again) {
            for (EnadrakeHutBlockEntity f : d.floors) {
                if (villagelessNear(f, c)) toEval(f, 20 + level.random.nextInt(20));
            }
        }
    }

    private static void settle(Column c, EnadrakeVillages reg, long a, long recheck) {
        for (EnadrakeHutBlockEntity f : c.floors) {
            if ((f.village.state != CONTACT && f.village.recheck == 0) || f.village.village(reg) != a) continue;
            f.village.state = SETTLED;
            f.village.id = a;
            f.village.recheck = recheck;
            f.setChanged();
        }
    }

    private static void groupByVillage(Long2ObjectLinkedOpenHashMap<List<Column>> into, List<Column> cols, EnadrakeVillages reg,
                                       Predicate<EnadrakeHutBlockEntity> floor, long skip, int cap) {
        for (Column d : cols) {
            for (EnadrakeHutBlockEntity f : d.floors) {
                if (!floor.test(f)) continue;
                long v = f.village.village(reg);
                if (v == NONE || v == skip) continue;
                List<Column> list = into.computeIfAbsent(v, k -> new ArrayList<>());
                if (list.size() < cap && (list.isEmpty() || list.get(list.size() - 1) != d)) list.add(d);
            }
        }
    }

    private static Comparator<Column> nearest(Column c) {
        return Comparator.comparingInt((Column d) -> chebyshev(d.x, d.z, c.x, c.z))
                .thenComparingInt(d -> Math.abs(d.base - c.base));
    }

    private static int chebyshev(int x0, int z0, int x1, int z1) {
        return Math.max(Math.abs(x0 - x1), Math.abs(z0 - z1));
    }

    private static boolean villagelessNear(EnadrakeHutBlockEntity f, Column c) {
        int y = f.getBlockPos().getY();
        return f.village.villageless() && y >= c.base - JOIN_V && y <= c.top() + JOIN_V;
    }

    public void onEnter(ServerLevel level, BlockPos pos, EnadrakeHutBlockEntity be, EnadrakeEntity e) {
        if (!isGrounded(level, pos)) return;
        EnadrakeVillages reg = EnadrakeVillages.get(level);
        long ev = reg.resolve(e.getVillageId());
        if (ev != NONE && reg.exists(ev)) {
            e.setVillageId(ev);
            reg.addResident(ev, e.getUUID());
            return;
        }
        if (!known()) return;
        long hv = reg.resolve(id);
        if (hv == NONE) {
            hv = reg.newVillageId(level.random);
            found(level, pos, reg, hv);
        }
        e.setVillageId(hv);
        reg.addResident(hv, e.getUUID());
    }

    /** An enadrake born in the hut belongs to its village, the native birth ignores the limit. */
    public void onBirth(ServerLevel level, BlockPos pos, EnadrakeEntity e) {
        if (!isGrounded(level, pos)) return;
        EnadrakeVillages reg = EnadrakeVillages.get(level);
        long v = village(reg);
        if (v == NONE) return;
        e.setVillageId(v);
        reg.addResident(v, e.getUUID());
    }

    public static void onBuilt(ServerLevel level, EnadrakeHutBlockEntity builder, BlockPos built) {
        if (!(level.getBlockEntity(built) instanceof EnadrakeHutBlockEntity hut)) return;
        if (!builder.village.isGrounded(level, builder.getBlockPos())) return;
        long v = builder.village.village(EnadrakeVillages.get(level));
        if (v == NONE) return;
        hut.village.preferred = v;
        hut.setChanged();
    }

    /** Released from a leash within 3 blocks of a villageless hut, the enadrake leaves its village and founds one there. */
    public static void onUnleash(ServerLevel level, EnadrakeEntity e) {
        BlockPos at = e.blockPosition();
        EnadrakeHutBlockEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-3, -3, -3), at.offset(3, 3, 3))) {
            if (!level.isLoaded(p) || !(level.getBlockState(p).getBlock() instanceof EnadrakeHutBlock)) continue;
            BlockPos q = p.immutable();
            if (!(level.getBlockEntity(q) instanceof EnadrakeHutBlockEntity hut)) continue;
            if (!hut.village.villageless() || !hut.village.isGrounded(level, q)) continue;
            double d = q.distToCenterSqr(e.position());
            if (d < bestD) {
                bestD = d;
                best = hut;
            }
        }
        if (best == null) return;
        EnadrakeVillages reg = EnadrakeVillages.get(level);
        reg.removeResident(e.getUUID());
        long f = reg.newVillageId(level.random);
        found(level, best.getBlockPos(), reg, f);
        e.setVillageId(f);
        reg.addResident(f, e.getUUID());
    }

    private static void found(ServerLevel level, BlockPos pos, EnadrakeVillages reg, long f) {
        Column col = Column.at(level, pos);
        if (col == null) return;
        for (EnadrakeHutBlockEntity hut : col.floors) {
            if (hut.village.villageless()) hut.village.enterContact(hut, reg, f, 20 + level.random.nextInt(20));
        }
        SeedCover.cover(level, reg, f, col.x, col.base, col.z);
        if (TRACE) TheBeyond.LOGGER.info("[villages] founded {} at {}", f, pos.toShortString());
    }

    public static boolean mayEnter(ServerLevel level, EnadrakeEntity e, EnadrakeHutBlockEntity hut) {
        if (!hut.village.isGrounded(level, hut.getBlockPos())) return true;
        EnadrakeVillages reg = EnadrakeVillages.get(level);
        long ev = e.villageOf(reg);
        long hv = hut.village.village(reg);
        if (ev != NONE) return hv == ev;
        if (!hut.village.known()) return false;
        return hv == NONE || reg.room(hv) > 0;
    }

    public static boolean mayStore(ServerLevel level, EnadrakeEntity e, EnadrakeHutBlockEntity hut) {
        if (!hut.village.isGrounded(level, hut.getBlockPos())) return true;
        EnadrakeVillages reg = EnadrakeVillages.get(level);
        long ev = e.villageOf(reg);
        return ev != NONE ? hut.village.village(reg) == ev : hut.village.known();
    }

    private static final class Column {
        final int x, z, base;
        final EnadrakeHutBlockEntity[] floors;

        Column(List<EnadrakeHutBlockEntity> list) {
            BlockPos p = list.get(0).getBlockPos();
            this.x = p.getX();
            this.z = p.getZ();
            this.base = p.getY();
            this.floors = list.toArray(new EnadrakeHutBlockEntity[0]);
        }

        int top() {
            return base + floors.length - 1;
        }

        int[] arr() {
            return new int[]{x, base, z, floors.length};
        }

        int[] floors(Predicate<EnadrakeHutBlockEntity> which) {
            int[] out = new int[floors.length * 3];
            int n = 0;
            for (int i = 0; i < floors.length; i++) {
                if (!which.test(floors[i])) continue;
                out[n++] = x;
                out[n++] = base + i;
                out[n++] = z;
            }
            return java.util.Arrays.copyOf(out, n);
        }

        static Column at(ServerLevel level, BlockPos pos) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) return null;
            int lo = pos.getY(), hi = pos.getY();
            while (lo - 1 >= level.getMinBuildHeight() && hutAt(chunk, pos.getX(), lo - 1, pos.getZ()) != null) lo--;
            while (hi + 1 < level.getMaxBuildHeight() && hutAt(chunk, pos.getX(), hi + 1, pos.getZ()) != null) hi++;
            List<EnadrakeHutBlockEntity> list = new ArrayList<>();
            for (int y = lo; y <= hi; y++) {
                EnadrakeHutBlockEntity hut = hutAt(chunk, pos.getX(), y, pos.getZ());
                if (hut == null) return null;
                list.add(hut);
            }
            return list.isEmpty() ? null : new Column(list);
        }

        private static EnadrakeHutBlockEntity hutAt(LevelChunk chunk, int x, int y, int z) {
            BlockPos p = new BlockPos(x, y, z);
            if (!(chunk.getBlockState(p).getBlock() instanceof EnadrakeHutBlock)) return null;
            return chunk.getBlockEntity(p) instanceof EnadrakeHutBlockEntity hut ? hut : null;
        }
    }

    private static final class Scan {
        private static final Comparator<EnadrakeHutBlockEntity> BY_Y = Comparator.comparingInt(h -> h.getBlockPos().getY());
        final List<Column> columns = new ArrayList<>();

        Scan(ServerLevel level, int x0, int z0, int x1, int z1) {
            Long2ObjectOpenHashMap<List<EnadrakeHutBlockEntity>> byXZ = new Long2ObjectOpenHashMap<>();
            for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
                for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                    LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) continue;
                    for (BlockEntity e : chunk.getBlockEntities().values()) {
                        if (!(e instanceof EnadrakeHutBlockEntity hut) || hut.isRemoved()) continue;
                        BlockPos p = e.getBlockPos();
                        if (p.getX() < x0 || p.getX() > x1 || p.getZ() < z0 || p.getZ() > z1) continue;
                        byXZ.computeIfAbsent(ChunkPos.asLong(p.getX(), p.getZ()), k -> new ArrayList<>()).add(hut);
                    }
                }
            }
            for (List<EnadrakeHutBlockEntity> list : byXZ.values()) {
                if (list.size() > 1) list.sort(BY_Y);
                int start = 0;
                for (int i = 1; i <= list.size(); i++) {
                    if (i == list.size() || list.get(i).getBlockPos().getY() != list.get(i - 1).getBlockPos().getY() + 1) {
                        columns.add(new Column(list.subList(start, i)));
                        start = i;
                    }
                }
            }
        }

        Column columnOf(BlockPos pos) {
            for (Column c : columns) {
                if (c.x == pos.getX() && c.z == pos.getZ() && pos.getY() >= c.base && pos.getY() <= c.top()) return c;
            }
            return null;
        }
    }

    private static final class ChunkCells implements VillageReach.Cells {
        private static final BlockState AIR = Blocks.AIR.defaultBlockState();
        private final ServerLevel level;
        private final LevelChunk[] chunks;
        private final boolean[] fetched;
        private final int cx0, cz0, cw, cd, minY, maxY;
        boolean incomplete;

        ChunkCells(ServerLevel level, int[] boxXZ) {
            this.level = level;
            cx0 = (boxXZ[0] - 1) >> 4;
            cz0 = (boxXZ[1] - 1) >> 4;
            cw = ((boxXZ[2] + 1) >> 4) - cx0 + 1;
            cd = ((boxXZ[3] + 1) >> 4) - cz0 + 1;
            chunks = new LevelChunk[cw * cd];
            fetched = new boolean[cw * cd];
            minY = level.getMinBuildHeight();
            maxY = level.getMaxBuildHeight();
        }

        private BlockState state(int x, int y, int z) {
            int i = (x >> 4) - cx0, k = (z >> 4) - cz0;
            LevelChunk c = null;
            if (i >= 0 && i < cw && k >= 0 && k < cd) {
                int at = i * cd + k;
                if (!fetched[at]) {
                    fetched[at] = true;
                    chunks[at] = level.getChunkSource().getChunkNow(cx0 + i, cz0 + k);
                }
                c = chunks[at];
            }
            if (c == null) {
                incomplete = true;
                return null;
            }
            LevelChunkSection s = c.getSection(c.getSectionIndex(y));
            return s.hasOnlyAir() ? AIR : s.getBlockState(x & 15, y & 15, z & 15);
        }

        @Override
        public byte cls(int x, int y, int z) {
            if (y < minY || y >= maxY) return VillageReach.BLOCKED;
            BlockState s = state(x, y, z);
            if (s == null || s.getBlock() instanceof EnadrakeHutBlock) return VillageReach.BLOCKED;
            if (s.blocksMotion()) return VillageReach.FLOOR;
            return s.getFluidState().isEmpty() ? VillageReach.PASS : VillageReach.BLOCKED;
        }

        @Override
        public boolean air(int x, int y, int z) {
            if (y < minY || y >= maxY) return false;
            BlockState s = state(x, y, z);
            return s != null && s.isAir();
        }
    }
}
