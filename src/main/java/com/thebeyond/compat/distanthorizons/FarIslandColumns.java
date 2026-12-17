package com.thebeyond.compat.distanthorizons;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep;
import com.seibel.distanthorizons.api.interfaces.block.IDhApiBiomeWrapper;
import com.seibel.distanthorizons.api.interfaces.block.IDhApiBlockStateWrapper;
import com.seibel.distanthorizons.api.interfaces.factories.IDhApiWrapperFactory;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint;
import com.seibel.distanthorizons.api.objects.data.IDhApiFullDataSource;
import com.thebeyond.TheBeyond;
import com.thebeyond.api.worldgen.BeyondTerrainState;
import com.thebeyond.common.registry.BeyondBlocks;
import com.thebeyond.common.worldgen.AuroraciteFloor;
import com.thebeyond.common.worldgen.BeyondEndChunkGenerator;
import com.thebeyond.common.worldgen.features.AuroraciteLayerFeature;
import it.unimi.dsi.fastutil.objects.ObjectLists;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Distant Horizons' fast pass keeps one height per column, which would turn the End's stacked islands into walls. */
public final class FarIslandColumns {
    private static final AtomicBoolean FIRST_LOGGED = new AtomicBoolean();
    private static final AtomicBoolean FAILURE_LOGGED = new AtomicBoolean();
    private static final int FLOOR_HEIGHT = 2;

    private final IDhApiLevelWrapper wrapper;
    private final ServerLevel level;
    private final BeyondEndChunkGenerator generator;
    private final RandomState random;
    private final SurfaceRules.Context surface;
    private final SurfaceRules.SurfaceRule surfaceRule;
    private final SimplexNoise floorNoise;
    private final IDhApiWrapperFactory factory = DhApi.Delayed.wrapperFactory;
    private final IDhApiBlockStateWrapper air, endStone, auroracite;
    private final int skyLight;
    private final boolean[] rock;
    private final List<DhApiTerrainDataPoint> points = new ArrayList<>();
    private Holder<Biome> biome;

    private FarIslandColumns(IDhApiLevelWrapper wrapper, ServerLevel level, BeyondEndChunkGenerator generator) {
        this.wrapper = wrapper;
        this.level = level;
        this.generator = generator;
        this.random = level.getChunkSource().randomState();
        NoiseGeneratorSettings settings = generator.generatorSettings().value();
        Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        ProtoChunk empty = new ProtoChunk(ChunkPos.ZERO, UpgradeData.EMPTY, level, biomes, null);
        Aquifer.FluidStatus noFluid = new Aquifer.FluidStatus(level.getMinBuildHeight(), settings.defaultFluid());
        NoiseChunk noise = NoiseChunk.forChunk(empty, random, new Beardifier(ObjectLists.<Beardifier.Rigid>emptyList().iterator(),
                ObjectLists.<JigsawJunction>emptyList().iterator()), settings, (x, y, z) -> noFluid, Blender.empty());
        this.surface = new SurfaceRules.Context(random.surfaceSystem(), random, empty, noise, pos -> biome, biomes,
                new WorldGenerationContext(generator, level));
        this.surfaceRule = settings.surfaceRule().apply(surface);
        this.floorNoise = AuroraciteLayerFeature.noiseFor(level.getSeed());
        this.air = factory.getAirBlockStateWrapper();
        this.endStone = wrap(Blocks.END_STONE.defaultBlockState());
        this.auroracite = wrap(BeyondBlocks.AURORACITE.get().defaultBlockState());
        this.skyLight = wrapper.hasSkyLight() ? 15 : 0;
        this.rock = new boolean[level.getHeight()];
    }

    public static boolean fill(IDhApiLevelWrapper wrapper, int minBlockX, int minBlockZ, int step, IDhApiFullDataSource section) {
        if (!(wrapper.getWrappedMcObject() instanceof ServerLevel level) || !BeyondTerrainState.isActive()
                || !(level.getChunkSource().getGenerator() instanceof BeyondEndChunkGenerator generator)) return false;
        try {
            FarIslandColumns columns = new FarIslandColumns(wrapper, level, generator);
            int width = section.getWidthInDataColumns();
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < width; z++) {
                    columns.read(minBlockX + x * step, minBlockZ + z * step);
                    section.setApiDataPointColumn(x, z, EDhApiWorldGenerationStep.SURFACE, columns.points);
                }
            }
            if (FIRST_LOGGED.compareAndSet(false, true)) {
                TheBeyond.LOGGER.info("[TheBeyond] Distant Horizons gets the far End islands in layers");
            }
            return true;
        } catch (Throwable t) {
            if (FAILURE_LOGGED.compareAndSet(false, true)) {
                TheBeyond.LOGGER.error("[TheBeyond] Far islands for Distant Horizons failed, its own pass will draw them as walls", t);
            }
            return false;
        }
    }

    private void read(int blockX, int blockZ) {
        points.clear();
        generator.naturalRock(blockX, blockZ, level, random, rock);
        surface.updateXZ(blockX, blockZ);
        boolean hasFloor = floorNoise.getValue(blockX * 0.1, blockZ * 0.1) > 0.0
                && AuroraciteFloor.at(generator.getBiomeSource(), blockX, blockZ);
        int floor = hasFloor ? FLOOR_HEIGHT : 0;
        int airTop = rock.length;
        IDhApiBiomeWrapper above = null;
        for (int top = rock.length; top > floor; top--) {
            if (!rock[top - 1]) continue;
            int bottom = top - 1;
            while (bottom > floor && rock[bottom - 1]) bottom--;
            int core = (bottom + top - 1) / 2;
            above = enterBiome(blockX, top - 1, blockZ);
            add(top, airTop, air, skyLight, above);
            add(top - 1, top, rockAt(blockX, top - 1, blockZ, bottom, top), skyLight, above);
            add(bottom, top - 1, rockAt(blockX, core, blockZ, bottom, top), 0, above);
            airTop = bottom;
            top = bottom;
        }
        IDhApiBiomeWrapper lowest = enterBiome(blockX, 0, blockZ);
        add(floor, airTop, air, skyLight, above == null ? lowest : above);
        add(0, floor, auroracite, skyLight, lowest);
    }

    private IDhApiBiomeWrapper enterBiome(int blockX, int height, int blockZ) {
        biome = generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(blockX),
                QuartPos.fromBlock(level.getMinBuildHeight() + height), QuartPos.fromBlock(blockZ), random.sampler());
        return factory.getBiomeWrapper(new Object[]{biome}, wrapper);
    }

    private IDhApiBlockStateWrapper rockAt(int blockX, int height, int blockZ, int bottom, int top) {
        int y = level.getMinBuildHeight() + height;
        surface.updateY(top - height, height - bottom + 1, Integer.MIN_VALUE, blockX, y, blockZ);
        BlockState painted = surfaceRule.tryApply(blockX, y, blockZ);
        return painted == null ? endStone : wrap(painted);
    }

    private IDhApiBlockStateWrapper wrap(BlockState state) {
        return factory.getBlockStateWrapper(new Object[]{state}, wrapper);
    }

    private void add(int bottom, int top, IDhApiBlockStateWrapper block, int sky, IDhApiBiomeWrapper in) {
        if (top > bottom) points.add(DhApiTerrainDataPoint.create((byte) 0, 0, sky, bottom, top, block, in));
    }
}
