package com.thebeyond.common.village;

import com.thebeyond.TheBeyond;
import com.thebeyond.common.entity.EnadrakeEntity;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Predicate;

/** Enadrake villages of one dimension: huts, residents and planted sprouts, with merged villages kept as aliases. */
public final class EnadrakeVillages extends SavedData {
    public static final String DATA_NAME = "the_beyond_enadrake_villages";
    public static final long NONE = Long.MIN_VALUE;
    // forget a resident unseen for three days of loaded village time, since a crash or a deleted chunk sends no removal event
    private static final long FORGET = 72000;
    private static final long BUDGET_NS = 1_000_000;

    private static final class Village {
        final long id;
        final LongOpenHashSet huts = new LongOpenHashSet();
        final LongOpenHashSet sprouts = new LongOpenHashSet();
        final Object2LongOpenHashMap<UUID> residents = new Object2LongOpenHashMap<>();
        long active;
        long window = Long.MIN_VALUE;
        int cursor;

        Village(long id) {
            this.id = id;
        }

        boolean empty() {
            return huts.isEmpty() && sprouts.isEmpty() && residents.isEmpty();
        }
    }

    private final Long2ObjectOpenHashMap<Village> villages = new Long2ObjectOpenHashMap<>();
    private final Long2LongOpenHashMap aliases = new Long2LongOpenHashMap();
    private final Long2LongOpenHashMap hutOwner = new Long2LongOpenHashMap();
    private final Long2LongOpenHashMap sproutOwner = new Long2LongOpenHashMap();
    private final Object2LongOpenHashMap<UUID> residentOwner = new Object2LongOpenHashMap<>();
    private long budgetTick = Long.MIN_VALUE;
    private long budgetLeft;

    public EnadrakeVillages() {
        aliases.defaultReturnValue(NONE);
        hutOwner.defaultReturnValue(NONE);
        sproutOwner.defaultReturnValue(NONE);
        residentOwner.defaultReturnValue(NONE);
    }

    private static final Factory<EnadrakeVillages> FACTORY = new Factory<>(EnadrakeVillages::new, EnadrakeVillages::load);

    public static Factory<EnadrakeVillages> factory() {
        return FACTORY;
    }

    private record Cached(ServerLevel level, EnadrakeVillages registry) {}

    private static Cached cached;

    public static EnadrakeVillages get(ServerLevel level) {
        if (!level.getServer().isSameThread()) return level.getDataStorage().computeIfAbsent(factory(), DATA_NAME);
        Cached c = cached;
        if (c != null && c.level == level) return c.registry;
        EnadrakeVillages reg = level.getDataStorage().computeIfAbsent(factory(), DATA_NAME);
        cached = new Cached(level, reg);
        return reg;
    }

    public static void clearCache() {
        cached = null;
    }

    @Nullable
    public static EnadrakeVillages peek(ServerLevel level) {
        if (!level.getServer().isSameThread()) return null;
        return level.getDataStorage().get(factory(), DATA_NAME);
    }

    public static void onHutRemoved(Level level, BlockPos pos) {
        if (level instanceof ServerLevel sl && peek(sl) instanceof EnadrakeVillages reg) reg.removeHut(pos.asLong());
    }

    public static void onSproutRemoved(Level level, BlockPos pos) {
        if (level instanceof ServerLevel sl && peek(sl) instanceof EnadrakeVillages reg) reg.removeSprout(pos.asLong());
    }

    public static void onHatch(ServerLevel level, BlockPos pos, EnadrakeEntity e) {
        EnadrakeVillages reg = peek(level);
        long v = reg == null ? NONE : reg.sproutVillage(pos.asLong());
        if (v == NONE) return;
        e.setVillageId(v);
        reg.addResident(v, e.getUUID());
    }

    public static final String FALLING_TAG = "TheBeyondVillage";

    public static void onSproutLanded(Level level, BlockPos pos, Entity falling) {
        if (!(level instanceof ServerLevel sl) || !falling.getPersistentData().contains(FALLING_TAG, Tag.TAG_LONG)) return;
        EnadrakeVillages reg = peek(sl);
        long v = reg == null ? NONE : reg.resolve(falling.getPersistentData().getLong(FALLING_TAG));
        if (v != NONE && reg.exists(v) && reg.room(v) > 0) reg.addSprout(v, pos.asLong());
    }

    /** Follows a merge to the surviving id. An id with no record stays valid: its huts register when their chunk loads. */
    public long resolve(long id) {
        if (id == NONE) return NONE;
        long to = aliases.get(id);
        return to == NONE ? id : to;
    }

    public boolean exists(long id) {
        return villages.containsKey(resolve(id));
    }

    public long hutVillage(long pos) {
        return hutOwner.get(pos);
    }

    public long sproutVillage(long pos) {
        return sproutOwner.get(pos);
    }

    public long residentVillage(UUID uuid) {
        return residentOwner.getLong(uuid);
    }

    public int room(long id) {
        Village v = villages.get(resolve(id));
        return v == null ? 0 : v.huts.size() - v.residents.size() - v.sprouts.size();
    }

    public boolean hasRoom(long id) {
        long v = resolve(id);
        Village r = v == NONE ? null : villages.get(resolve(v));
        return r != null && r.huts.size() - r.residents.size() - r.sprouts.size() > 0;
    }

    public LongSet huts(long id) {
        Village v = villages.get(resolve(id));
        return v == null ? LongSets.EMPTY_SET : LongSets.unmodifiable(v.huts);
    }

    private Village village(long id) {
        return villages.computeIfAbsent(id, Village::new);
    }

    public void addHut(long id, long pos) {
        id = resolve(id);
        if (id == NONE) return;
        long old = hutOwner.get(pos);
        if (old == id) return;
        if (old != NONE) detach(old, pos, true);
        village(id).huts.add(pos);
        hutOwner.put(pos, id);
        setDirty();
    }

    public void removeHut(long pos) {
        long old = hutOwner.remove(pos);
        if (old == NONE) return;
        detach(old, pos, true);
        setDirty();
    }

    public void addSprout(long id, long pos) {
        id = resolve(id);
        if (id == NONE) return;
        long old = sproutOwner.get(pos);
        if (old == id) return;
        if (old != NONE) detach(old, pos, false);
        village(id).sprouts.add(pos);
        sproutOwner.put(pos, id);
        setDirty();
    }

    public void removeSprout(long pos) {
        long old = sproutOwner.remove(pos);
        if (old == NONE) return;
        detach(old, pos, false);
        setDirty();
    }

    private void detach(long id, long pos, boolean hut) {
        Village v = villages.get(id);
        if (v == null) return;
        (hut ? v.huts : v.sprouts).remove(pos);
        dropIfEmpty(v);
    }

    public void addResident(long id, UUID uuid) {
        id = resolve(id);
        if (id == NONE) return;
        long old = residentOwner.getLong(uuid);
        if (old != id) {
            if (old != NONE) removeResident(uuid);
            residentOwner.put(uuid, id);
        }
        Village v = village(id);
        v.residents.put(uuid, v.active);
        setDirty();
    }

    public void removeResident(UUID uuid) {
        long old = residentOwner.removeLong(uuid);
        if (old == NONE) return;
        Village v = villages.get(old);
        if (v != null) {
            v.residents.removeLong(uuid);
            dropIfEmpty(v);
        }
        setDirty();
    }

    private void dropIfEmpty(Village v) {
        if (!v.empty()) return;
        villages.remove(v.id);
        aliases.long2LongEntrySet().removeIf(e -> e.getLongValue() == v.id);
    }

    public long merge(long a, long b) {
        a = resolve(a);
        b = resolve(b);
        if (a == NONE) return b;
        if (b == NONE || a == b) return a;
        Village va = village(a), vb = village(b);
        boolean keepA = va.huts.size() > vb.huts.size() || (va.huts.size() == vb.huts.size() && a < b);
        Village s = keepA ? va : vb, g = keepA ? vb : va;
        for (LongIterator it = g.huts.iterator(); it.hasNext(); ) {
            long pos = it.nextLong();
            s.huts.add(pos);
            hutOwner.put(pos, s.id);
        }
        for (LongIterator it = g.sprouts.iterator(); it.hasNext(); ) {
            long pos = it.nextLong();
            s.sprouts.add(pos);
            sproutOwner.put(pos, s.id);
        }
        for (Object2LongMap.Entry<UUID> e : g.residents.object2LongEntrySet()) {
            long seen = s.active - (g.active - e.getLongValue());
            s.residents.put(e.getKey(), Math.max(seen, s.residents.getOrDefault(e.getKey(), Long.MIN_VALUE)));
            residentOwner.put(e.getKey(), s.id);
        }
        villages.remove(g.id);
        for (Long2LongMap.Entry e : aliases.long2LongEntrySet()) {
            if (e.getLongValue() == g.id) e.setValue(s.id);
        }
        aliases.put(g.id, s.id);
        setDirty();
        return s.id;
    }

    /** A new id for a village founded at runtime: Y field -2048 never matches a totem seed position. */
    public long newVillageId(RandomSource random) {
        long id;
        do {
            id = (random.nextLong() & ~0xFFFL) | 0x800L;
        } while (villages.containsKey(id) || aliases.containsKey(id));
        return id;
    }

    public boolean beat(long id, long gameTime, Predicate<UUID> loaded) {
        Village v = villages.get(resolve(id));
        if (v == null) return false;
        long w = Math.floorDiv(gameTime, 100);
        if (w == v.window) return false;
        v.window = w;
        v.active += 100;
        v.residents.object2LongEntrySet().removeIf(e -> {
            if (v.active - e.getLongValue() <= FORGET) return false;
            // huts tick one chunk past the simulation distance, where a loaded resident is frozen and cannot mark itself seen
            if (loaded.test(e.getKey())) {
                e.setValue(v.active);
                return false;
            }
            residentOwner.removeLong(e.getKey());
            return true;
        });
        dropIfEmpty(v);
        setDirty();
        return true;
    }

    public long nextHut(long id) {
        Village v = villages.get(resolve(id));
        return v == null ? NONE : pick(v, v.huts);
    }

    public long nextSprout(long id) {
        Village v = villages.get(resolve(id));
        return v == null ? NONE : pick(v, v.sprouts);
    }

    private static long pick(Village v, LongOpenHashSet set) {
        if (set.isEmpty()) return NONE;
        LongIterator it = set.iterator();
        it.skip((v.cursor++ & Integer.MAX_VALUE) % set.size());
        return it.nextLong();
    }

    public boolean budget(long gameTime) {
        if (gameTime != budgetTick) {
            budgetTick = gameTime;
            budgetLeft = BUDGET_NS;
        }
        return budgetLeft > 0;
    }

    public void spend(long nanos) {
        budgetLeft -= nanos;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        ListTag list = new ListTag();
        for (Village v : villages.values()) {
            CompoundTag t = new CompoundTag();
            t.putLong("Id", v.id);
            t.putLong("Active", v.active);
            t.putLongArray("Huts", v.huts.toLongArray());
            t.putLongArray("Sprouts", v.sprouts.toLongArray());
            long[] res = new long[v.residents.size() * 3];
            int i = 0;
            for (Object2LongMap.Entry<UUID> e : v.residents.object2LongEntrySet()) {
                res[i++] = e.getKey().getMostSignificantBits();
                res[i++] = e.getKey().getLeastSignificantBits();
                res[i++] = e.getLongValue();
            }
            t.putLongArray("Residents", res);
            list.add(t);
        }
        tag.put("Villages", list);
        long[] al = new long[aliases.size() * 2];
        int i = 0;
        for (Long2LongMap.Entry e : aliases.long2LongEntrySet()) {
            al[i++] = e.getLongKey();
            al[i++] = e.getLongValue();
        }
        tag.putLongArray("Aliases", al);
        return tag;
    }

    public static EnadrakeVillages load(CompoundTag tag, HolderLookup.Provider provider) {
        EnadrakeVillages data = new EnadrakeVillages();
        ListTag list = tag.getList("Villages", Tag.TAG_COMPOUND);
        for (int k = 0; k < list.size(); k++) {
            CompoundTag t = list.getCompound(k);
            long id = t.getLong("Id");
            if (id == NONE || data.villages.containsKey(id)) continue;
            Village v = data.village(id);
            v.active = t.getLong("Active");
            for (long pos : t.getLongArray("Huts")) {
                if (data.hutOwner.putIfAbsent(pos, id) == NONE) v.huts.add(pos);
            }
            for (long pos : t.getLongArray("Sprouts")) {
                if (data.sproutOwner.putIfAbsent(pos, id) == NONE) v.sprouts.add(pos);
            }
            long[] res = t.getLongArray("Residents");
            for (int i = 0; i + 2 < res.length; i += 3) {
                UUID uuid = new UUID(res[i], res[i + 1]);
                if (data.residentOwner.putIfAbsent(uuid, id) == NONE) v.residents.put(uuid, res[i + 2]);
            }
        }
        data.villages.values().removeIf(Village::empty);
        long[] al = tag.getLongArray("Aliases");
        for (int i = 0; i + 1 < al.length; i += 2) {
            // an alias must point at a live root, or a damaged save could form a chain or cycle
            if (al[i] != NONE && al[i] != al[i + 1] && !data.villages.containsKey(al[i]) && data.villages.containsKey(al[i + 1])) {
                data.aliases.put(al[i], al[i + 1]);
            }
        }
        int huts = data.hutOwner.size(), residents = data.residentOwner.size(), sprouts = data.sproutOwner.size();
        TheBeyond.LOGGER.info("Enadrake villages loaded: {} villages, {} huts, {} residents, {} sprouts, {} aliases",
                data.villages.size(), huts, residents, sprouts, data.aliases.size());
        return data;
    }
}
