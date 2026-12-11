package com.thebeyond.common.worldgen;

import com.thebeyond.common.registry.BeyondAttachments;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Drops the smaller of two crossing structures, since two mods' structure sets never see each other. */
public final class BeyondStructureArbiter {

    private BeyondStructureArbiter() {}

    private static final int PIECE_CROSS_DEPTH = 2;

    // Vanilla builds no structure farther than this from its start, and a chunk reads the starts of no farther chunk.
    private static final int SIGHT = 8;

    record Contender(Structure structure, ChunkPos chunk, BoundingBox box, Supplier<List<BoundingBox>> pieces) {

        static Contender of(StructureStart start) {
            return new Contender(start.getStructure(), start.getChunkPos(), start.getBoundingBox(),
                    () -> the_beyond$boxes(start.getPieces()));
        }

        /** Keeps the boxes of the birth, since building a start can move them. */
        static Contender frozen(StructureStart start) {
            return of(start.getStructure(), start.getChunkPos(), start.getPieces().stream()
                    .map(StructurePiece::getBoundingBox).map(b -> b.moved(0, 0, 0)).toList());
        }

        static Contender of(Structure structure, ChunkPos chunk, List<BoundingBox> boxes) {
            return new Contender(structure, chunk,
                    structure.adjustBoundingBox(BoundingBox.encapsulatingBoxes(boxes).orElseThrow()), () -> boxes);
        }
    }

    private static List<BoundingBox> the_beyond$boxes(List<StructurePiece> pieces) {
        return pieces.stream().map(StructurePiece::getBoundingBox).toList();
    }

    /** Vanilla's structures carry the progression, so they never yield. Ours yield like anyone else's. */
    private static boolean the_beyond$immune(ResourceLocation key) {
        return key == null || "minecraft".equals(key.getNamespace());
    }

    private static long the_beyond$volume(BoundingBox b) {
        return (long) b.getXSpan() * b.getYSpan() * b.getZSpan();
    }

    private static boolean the_beyond$yieldsTo(BoundingBox self, ResourceLocation selfKey,
            BoundingBox rival, ResourceLocation rivalKey) {
        long a = the_beyond$volume(self), b = the_beyond$volume(rival);
        if (a != b) return a < b;
        return selfKey.compareTo(rivalKey) > 0;
    }

    /** Needs two blocks of overlap on every axis, so touching faces do not count. */
    private static boolean the_beyond$piecesCross(Contender a, Contender b) {
        List<BoundingBox> rivals = b.pieces().get();
        for (BoundingBox ba : a.pieces().get()) {
            if (!ba.intersects(b.box())) continue;
            for (BoundingBox bb : rivals) {
                int dx = Math.min(ba.maxX(), bb.maxX()) - Math.max(ba.minX(), bb.minX()) + 1;
                int dy = Math.min(ba.maxY(), bb.maxY()) - Math.max(ba.minY(), bb.minY()) + 1;
                int dz = Math.min(ba.maxZ(), bb.maxZ()) - Math.max(ba.minZ(), bb.minZ()) + 1;
                if (dx >= PIECE_CROSS_DEPTH && dy >= PIECE_CROSS_DEPTH && dz >= PIECE_CROSS_DEPTH) return true;
            }
        }
        return false;
    }

    private static boolean the_beyond$beats(Contender rival, Contender self, Registry<Structure> structures) {
        if (rival.structure() == self.structure()) return false;   // same structure: its own spacing owns it
        if (!self.box().intersects(rival.box())) return false;
        ResourceLocation selfKey = structures.getKey(self.structure());
        ResourceLocation rivalKey = structures.getKey(rival.structure());
        if (selfKey == null || rivalKey == null) {
            if (BeyondGenDiagnostics.loggedArbitration.add("unnamed")) {
                com.thebeyond.TheBeyond.LOGGER.warn(
                        "[Beyond] structure overlap not judged: {} {} crosses a start this world's registry cannot name, {}",
                        selfKey, self.box(), rival.box());
            }
            return false;
        }
        if (the_beyond$immune(selfKey) || !the_beyond$yieldsTo(self.box(), selfKey, rival.box(), rivalKey)) return false;
        if (!the_beyond$piecesCross(self, rival)) return false;
        if (BeyondGenDiagnostics.TRACE && BeyondGenDiagnostics.loggedArbitration.add(selfKey + "|" + rivalKey)) {
            com.thebeyond.TheBeyond.LOGGER.debug("[Beyond] structure overlap: {} {} dropped, it was born inside {} {}",
                    selfKey, self.box(), rivalKey, rival.box());
        }
        return true;
    }

    /** The foreseen start that takes this ground, unless a bigger one takes it from that start too. */
    @org.jetbrains.annotations.Nullable
    private static Contender the_beyond$foreseenRival(Contender self, BeyondEndChunkGenerator generator,
            Registry<Structure> structures) {
        int maxX = SectionPos.blockToSectionCoord(self.box().maxX()) + SIGHT;
        int maxZ = SectionPos.blockToSectionCoord(self.box().maxZ()) + SIGHT;
        for (int x = SectionPos.blockToSectionCoord(self.box().minX()) - SIGHT; x <= maxX; x++) {
            for (int z = SectionPos.blockToSectionCoord(self.box().minZ()) - SIGHT; z <= maxZ; z++) {
                for (Contender rival : generator.the_beyond$foresee(new ChunkPos(x, z))) {
                    if (the_beyond$beats(rival, self, structures)
                            && the_beyond$foreseenRival(rival, generator, structures) == null) return rival;
                }
            }
        }
        return null;
    }

    /** The foreseen start a layout would lose to, so a seat can try another layout first. */
    @org.jetbrains.annotations.Nullable
    public static ResourceLocation wouldYieldTo(Structure structure, @org.jetbrains.annotations.Nullable ResourceLocation key,
            List<StructurePiece> pieces, BeyondEndChunkGenerator generator, Registry<Structure> structures) {
        if (key == null || pieces.isEmpty() || the_beyond$immune(key)) return null;
        Contender rival = the_beyond$foreseenRival(Contender.of(structure, null, the_beyond$boxes(pieces)), generator, structures);
        return rival == null ? null : structures.getKey(rival.structure());
    }

    /** Judges the starts of one chunk, strongest first, before another chunk can read them. */
    public static void arbitrateBirth(ChunkAccess chunk, BeyondEndChunkGenerator generator, Registry<Structure> structures) {
        List<StructureStart> born = new ArrayList<>(chunk.getAllStarts().values());
        born.removeIf(st -> st == null || !st.isValid());
        born.sort(Comparator.comparingLong((StructureStart st) -> -the_beyond$volume(st.getBoundingBox()))
                .thenComparing(st -> structures.getKey(st.getStructure()), Comparator.nullsLast(Comparator.naturalOrder())));
        List<Contender> standing = new ArrayList<>();
        for (StructureStart st : born) {
            Contender self = Contender.of(st);
            if (standing.stream().anyMatch(rival -> the_beyond$beats(rival, self, structures))
                    || the_beyond$foreseenRival(self, generator, structures) != null) {
                chunk.setStartForStructure(st.getStructure(), StructureStart.INVALID_START);
            } else standing.add(self);
        }
    }

    /** Whether the rival is in sight of every chunk the start is built or carved in, so that all of them agree. */
    private static boolean the_beyond$seenByAll(Contender self, ChunkPos rival) {
        int r = BeyondStructureCarver.CARVE_SCAN_REACH;
        int minX = Math.min(self.chunk().x, SectionPos.blockToSectionCoord(self.box().minX() - r));
        int maxX = Math.max(self.chunk().x, SectionPos.blockToSectionCoord(self.box().maxX() + r));
        int minZ = Math.min(self.chunk().z, SectionPos.blockToSectionCoord(self.box().minZ() - r));
        int maxZ = Math.max(self.chunk().z, SectionPos.blockToSectionCoord(self.box().maxZ() + r));
        return rival.x >= maxX - SIGHT && rival.x <= minX + SIGHT && rival.z >= maxZ - SIGHT && rival.z <= minZ + SIGHT;
    }

    /** Judges by the chunks in sight alone, the fallen included, so neither order nor a restart changes a verdict. */
    public static void arbitrate(WorldGenLevel level, ChunkAccess chunk, Collection<StructureStart> known) {
        Registry<Structure> structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        ChunkPos pos = chunk.getPos();
        List<StructureStart> judged = new ArrayList<>(known);
        judged.removeIf(st -> st.getChunkPos().getChessboardDistance(pos) <= SIGHT);
        List<Contender> rivals = new ArrayList<>();
        for (int x = pos.x - SIGHT; x <= pos.x + SIGHT; x++) {
            for (int z = pos.z - SIGHT; z <= pos.z + SIGHT; z++) {
                ChunkAccess home = level.getChunk(x, z);
                // A start whose chunk is already decorated has blocks in place, so dropping it now would leave half of it.
                boolean settled = home.getPersistedStatus().isOrAfter(ChunkStatus.FEATURES);
                for (StructureStart st : home.getAllStarts().values()) {
                    if (st == null || !st.isValid()) continue;
                    rivals.add(Contender.of(st));
                    if (!settled) judged.add(st);
                }
                Map<ResourceLocation, List<BoundingBox>> dropped = home.getExistingDataOrNull(BeyondAttachments.DROPPED_STARTS);
                if (dropped == null) continue;
                dropped.forEach((key, boxes) -> {
                    Structure structure = structures.get(key);
                    if (structure != null && !boxes.isEmpty()) rivals.add(Contender.of(structure, home.getPos(), boxes));
                });
            }
        }
        boolean ownDropped = false;
        for (StructureStart st : judged) {
            if (!BeyondStructureCarver.the_beyond$bboxNearChunk(st.getBoundingBox(), pos)) continue;
            Contender self = Contender.of(st);
            if (rivals.stream().noneMatch(rival -> the_beyond$seenByAll(self, rival.chunk())
                    && the_beyond$beats(rival, self, structures))) continue;
            Structure structure = st.getStructure();
            LongSet references = chunk.getReferencesForStructure(structure);
            if (references.contains(st.getChunkPos().toLong())) references.remove(st.getChunkPos().toLong());
            known.removeIf(k -> k.getStructure() == structure && k.getChunkPos().equals(st.getChunkPos()));
            if (!st.getChunkPos().equals(pos)) continue;
            Map<ResourceLocation, List<BoundingBox>> dropped = new HashMap<>(chunk.getData(BeyondAttachments.DROPPED_STARTS));
            dropped.put(structures.getKey(structure), self.pieces().get());
            chunk.setData(BeyondAttachments.DROPPED_STARTS, dropped);
            chunk.setStartForStructure(structure, StructureStart.INVALID_START);
            ownDropped = true;
        }
        if (ownDropped) level.getLevel().onStructureStartsAvailable(chunk);   // otherwise /locate keeps naming it
    }
}
