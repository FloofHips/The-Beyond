package com.thebeyond.common.worldgen;

import com.thebeyond.common.registry.BeyondTags;
import com.thebeyond.mixin.StructureTemplateAccessor;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class FloaterStones {
    private FloaterStones() {}

    public interface Keeper {
        @Nullable String the_beyond$stoneOwner(BlockPos pos);
    }

    public static boolean isStone(WorldGenLevel level, BlockPos pos) {
        return level instanceof Keeper keeper && keeper.the_beyond$stoneOwner(pos) != null;
    }

    public static Long2ObjectMap<String> near(WorldGenRegion region) {
        if (region.getLevel().dimension() != Level.END) return Long2ObjectMaps.emptyMap();
        Long2ObjectMap<String> stones = new Long2ObjectOpenHashMap<>();
        for (Holder<Structure> floater : region.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getTagOrEmpty(BeyondTags.FLOATS_BESIDE_ISLANDS)) {
            LongSet homes = new LongOpenHashSet();
            ChunkPos.rangeClosed(region.getCenter(), 1).forEach(near -> homes.addAll(region.getChunk(near.x, near.z,
                    ChunkStatus.STRUCTURE_REFERENCES).getReferencesForStructure(floater.value())));
            homes.forEach((long home) -> {
                int x = ChunkPos.getX(home), z = ChunkPos.getZ(home);
                if (!region.hasChunk(x, z)) return;
                StructureStart start = region.getChunk(x, z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(floater.value());
                if (start != null) claim(start, floater.unwrapKey().orElseThrow().toString(), stones);
            });
        }
        return stones;
    }

    private static void claim(StructureStart start, String owner, Long2ObjectMap<String> stones) {
        for (StructurePiece piece : start.getPieces()) {
            if (!(piece instanceof TemplateStructurePiece part)) continue;
            List<StructureTemplate.Palette> palettes = ((StructureTemplateAccessor) part.template()).the_beyond$palettes();
            if (palettes.isEmpty()) continue;
            for (StructureTemplate.StructureBlockInfo block : part.placeSettings().getRandomPalette(palettes, part.templatePosition()).blocks()) {
                if (block.state().isAir()) continue;
                BlockPos at = StructureTemplate.calculateRelativePosition(part.placeSettings(), block.pos());
                stones.put(at.offset(part.templatePosition()).asLong(), owner);
            }
        }
    }
}
