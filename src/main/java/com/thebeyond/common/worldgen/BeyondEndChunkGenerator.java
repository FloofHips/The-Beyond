package com.thebeyond.common.worldgen;

import com.thebeyond.api.worldgen.BeyondClearings;
import com.thebeyond.api.worldgen.BeyondForeignStructureProfiles;
import com.thebeyond.api.worldgen.BeyondTerrainState;
import com.thebeyond.api.worldgen.StructureIntegrationProfile;
import com.thebeyond.internal.worldgen.BeyondTerrainStateInternal;
import com.google.common.annotations.VisibleForTesting;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.thebeyond.util.HashSimplexNoise;
import com.thebeyond.util.WorldSeedHolder;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import com.thebeyond.mixin.SinglePoolElementAccessor;
import com.thebeyond.mixin.StructureTemplateAccessor;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.levelgen.synth.PerlinSimplexNoise;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import java.text.DecimalFormat;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.thebeyond.common.worldgen.BeyondStructureCarver.BEARD_LAT_REACH;
import static com.thebeyond.common.worldgen.BeyondStructureCarver.DT3_CAP;
import static com.thebeyond.common.worldgen.BeyondStructureCarver.FOUNDATION_DEPTH;

public class BeyondEndChunkGenerator extends NoiseBasedChunkGenerator {
    public static final MapCodec<BeyondEndChunkGenerator> CODEC = RecordCodecBuilder.mapCodec((p_255585_) -> {
        return p_255585_.group(BiomeSource.CODEC.fieldOf("biome_source").forGetter((p_255584_) -> {
            return p_255584_.biomeSource;
        }), NoiseGeneratorSettings.CODEC.fieldOf("settings").forGetter((p_224278_) -> {
            return p_224278_.settings;
        })).apply(p_255585_, p_255585_.stable(BeyondEndChunkGenerator::new));
    });

    private final Holder<NoiseGeneratorSettings> settings;
    public static volatile HashSimplexNoise simplexNoise;
    public static volatile HashSimplexNoise biomeSimplexNoise;
    public static volatile HashSimplexNoise warpZSimplexNoise;
    public static volatile PerlinSimplexNoise globalHOffsetNoise;
    public static volatile PerlinSimplexNoise globalVOffsetNoise;
    public static volatile PerlinSimplexNoise globalCOffsetNoise;
    private double islandRadius = 75.0;
    private double buffer = 700.0;
    public static long seed = 1;

    static final double DEFAULT_WORLD_HEIGHT = 192;

    private static final int BASELINE_DIM_RANGE = 256;

    public static double getWorldHeight() {
        int dimMinY = BeyondTerrainState.getDimMinY();
        int dimMaxY = BeyondTerrainState.getDimMaxY();
        int dimRange = dimMaxY - dimMinY;
        if (dimRange <= BASELINE_DIM_RANGE) return DEFAULT_WORLD_HEIGHT;
        return DEFAULT_WORLD_HEIGHT * ((double) dimRange / BASELINE_DIM_RANGE);
    }

    private static final int NUM_OCTAVES = 4;
    private static final double LACUNARITY = 2.0;
    private static final double PERSISTENCE = 0.5;
    private static final int TERRAIN_Y_OFFSET = 32;
    static final double MAX_NOISE = 1.20;
    static final double OCTAVE_BOUND = 1.0;
    // octave 0 changes at most 6.31 per unit of y input on any seed, plus 0.0059 at each of two simplex seams, rounded up below
    static final double OCTAVE0_SLOPE = 6.6;
    static final double OCTAVE0_SEAMS = 0.013;
    private static final double[] REMAINING_AMPLITUDE = new double[NUM_OCTAVES];
    private static final double TOTAL_AMPLITUDE;
    static {
        double[] amp = new double[NUM_OCTAVES];
        double a = 1.0, total = 0.0;
        for (int i = 0; i < NUM_OCTAVES; i++) { amp[i] = a; total += a; a *= PERSISTENCE; }
        TOTAL_AMPLITUDE = total;
        for (int i = 0; i < NUM_OCTAVES; i++) {
            double rest = 0.0;
            for (int j = i + 1; j < NUM_OCTAVES; j++) rest += amp[j];
            REMAINING_AMPLITUDE[i] = rest;
        }
    }

    private static final double[] OCTAVE_WRAP_FACTORS = {1.00, 0.91, 0.83, 0.77};

    static int pingPongWrap(int input, int min, int max) {
        int range = max - min;
        int wrap = range * 2;

        int x = (input - min) % wrap;
        if (x < 0) x += wrap;

        if (x > range) {
            x = wrap - x;
        }

        return x + min;
    }

    public static volatile BeyondTerrainParams activeTerrainParams = BeyondTerrainParams.DEFAULTS;

    static final int WRAP_RANGE = BeyondTerrainParams.DEFAULTS.wrapRange();

    /** The one wrap and warp transform, every density, biome and heightmap query must go through it. */
    public static long computeWrappedCoords(int globalX, int globalZ) {
        return computeWrappedCoords(globalX, globalZ, activeTerrainParams);
    }

    public static long computeWrappedCoords(int globalX, int globalZ, BeyondTerrainParams params) {
        int wrapRange = params.wrapRange();

        HashSimplexNoise snoise = simplexNoise;
        HashSimplexNoise zsnoise = warpZSimplexNoise;
        if (snoise == null || zsnoise == null) {
            int rawX = pingPongWrap(globalX, -wrapRange, wrapRange);
            int rawZ = pingPongWrap(globalZ, -wrapRange, wrapRange);
            return ((long) rawX << 32) | ((long) rawZ & 0xFFFFFFFFL);
        }
        int warpedInputX;
        int warpedInputZ;
        if (warpDisabled) {
            warpedInputX = globalX;
            warpedInputZ = globalZ;
        } else {
            double warpScale = params.warpScale();
            double warpAmplitude = params.warpAmplitude();
            double warpInX = globalX * warpScale;
            double warpInZ = globalZ * warpScale;
            double warpX = snoise.getValue(warpInX, warpInZ) * warpAmplitude;
            double warpZ = zsnoise.getValue(warpInX, warpInZ) * warpAmplitude;
            warpedInputX = (int) (globalX + warpX);
            warpedInputZ = (int) (globalZ + warpZ);
        }
        int wrappedX;
        int wrappedZ;
        if (wrapDisabled) {
            wrappedX = warpedInputX;
            wrappedZ = warpedInputZ;
        } else {
            wrappedX = pingPongWrap(warpedInputX, -wrapRange, wrapRange);
            wrappedZ = pingPongWrap(warpedInputZ, -wrapRange, wrapRange);
        }
        return ((long) wrappedX << 32) | ((long) wrappedZ & 0xFFFFFFFFL);
    }

    public static int unpackWrappedX(long packed) { return (int) (packed >> 32); }
    public static int unpackWrappedZ(long packed) { return (int) packed; }

    /** Index k of every array belongs to the same octave, since each octave wraps at a range of its own. */
    private static void computeOctaveFields(
            int globalX, int globalZ,
            BeyondTerrainParams params,
            double[] hScales, double[] vScales,
            int[] wrappedXs, int[] wrappedZs,
            PerlinSimplexNoise hNoise, PerlinSimplexNoise vNoise) {
        int baseWrapRange = params.wrapRange();
        double warpScale = params.warpScale();
        double warpAmplitude = params.warpAmplitude();

        HashSimplexNoise snoise = simplexNoise;
        HashSimplexNoise zsnoise = warpZSimplexNoise;
        int warpedInputX;
        int warpedInputZ;
        if (snoise == null || zsnoise == null || warpDisabled) {
            warpedInputX = globalX;
            warpedInputZ = globalZ;
        } else {
            double warpInX = globalX * warpScale;
            double warpInZ = globalZ * warpScale;
            double warpX = snoise.getValue(warpInX, warpInZ) * warpAmplitude;
            double warpZ = zsnoise.getValue(warpInX, warpInZ) * warpAmplitude;
            warpedInputX = (int) (globalX + warpX);
            warpedInputZ = (int) (globalZ + warpZ);
        }

        double frequency = 1.0;
        for (int k = 0; k < NUM_OCTAVES; k++) {
            // never under MIN_WRAP_RANGE, since a datapack's smallest wrap_range times 0.77 would fall below it
            int wrapRange_k = Math.max(
                    BeyondTerrainParams.MIN_WRAP_RANGE,
                    (int) (baseWrapRange * OCTAVE_WRAP_FACTORS[k]));

            int wrappedX;
            int wrappedZ;
            if (wrapDisabled) {
                wrappedX = warpedInputX;
                wrappedZ = warpedInputZ;
            } else {
                wrappedX = pingPongWrap(warpedInputX, -wrapRange_k, wrapRange_k);
                wrappedZ = pingPongWrap(warpedInputZ, -wrapRange_k, wrapRange_k);
            }
            wrappedXs[k] = wrappedX;
            wrappedZs[k] = wrappedZ;

            Double hOverride = hScaleOverride;
            Double vOverride = vScaleOverride;
            double hBase = (hOverride != null) ? hOverride : getHorizontalBaseScale(wrappedX, wrappedZ, hNoise);
            double vBase = (vOverride != null) ? vOverride : getVerticalBaseScale(wrappedX, wrappedZ, vNoise);
            hScales[k] = hBase * frequency;
            vScales[k] = vBase * frequency;

            frequency *= LACUNARITY;
        }
    }

    public BeyondEndChunkGenerator(BiomeSource biomeSource, Holder<NoiseGeneratorSettings> settings) {
        super(biomeSource, settings);
        this.settings = settings;
    }

    public void computeNoisesIfNotPresent(RandomState randomState) {
        if (simplexNoise == null || biomeSimplexNoise == null || warpZSimplexNoise == null || globalHOffsetNoise == null || globalVOffsetNoise == null || globalCOffsetNoise == null) {
            long worldSeed = ((WorldSeedHolder) (Object) randomState).the_Beyond$getWorldSeed();
            computeNoisesIfNotPresent(worldSeed);
        }
    }

    public void computeNoisesIfNotPresent(long worldSeed) {
        if (simplexNoise == null || biomeSimplexNoise == null || warpZSimplexNoise == null || globalHOffsetNoise == null || globalVOffsetNoise == null || globalCOffsetNoise == null) {
            synchronized (BeyondEndChunkGenerator.class) {
                if (simplexNoise == null || biomeSimplexNoise == null || warpZSimplexNoise == null || globalHOffsetNoise == null || globalVOffsetNoise == null || globalCOffsetNoise == null) {

                    seed = worldSeed;
                    // the seed offsets follow one another, so the next free one is +6 and none may be used twice
                    RandomSource random1 = RandomSource.create(worldSeed);
                    RandomSource random2 = RandomSource.create(worldSeed + 1);
                    RandomSource random3 = RandomSource.create(worldSeed + 2);
                    RandomSource random4 = RandomSource.create(worldSeed + 3);
                    RandomSource random5 = RandomSource.create(worldSeed + 4);
                    RandomSource random6 = RandomSource.create(worldSeed + 5);

                    simplexNoise = new HashSimplexNoise(random1);
                    globalHOffsetNoise = new PerlinSimplexNoise(random2, Collections.singletonList(1));
                    globalVOffsetNoise = new PerlinSimplexNoise(random3, Collections.singletonList(1));
                    globalCOffsetNoise = new PerlinSimplexNoise(random4, Collections.singletonList(1));
                    biomeSimplexNoise = new HashSimplexNoise(random5);
                    warpZSimplexNoise = new HashSimplexNoise(random6);
                }
            }
        }
    }

    public static void resetNoises() {
        synchronized (BeyondEndChunkGenerator.class) {
            simplexNoise = null;
            biomeSimplexNoise = null;
            warpZSimplexNoise = null;
            globalHOffsetNoise = null;
            globalVOffsetNoise = null;
            globalCOffsetNoise = null;
            seed = 1;
        }
    }

    /** The carver reads real blocks from the templates, so while this is null it falls back to the boxes of the pieces. */
    static volatile StructureTemplateManager the_beyond$templateManager;

    private static final int FORESEEN_CAP = 1 << 16;
    private static final ThreadLocal<Boolean> FORESEEING = ThreadLocal.withInitial(() -> false);
    private final Map<Long, List<BeyondStructureArbiter.Contender>> the_beyond$foreseen = new ConcurrentHashMap<>();
    private final Map<Long, List<StructureStart>> the_beyond$unborn = new ConcurrentHashMap<>();
    private volatile Function<ChunkPos, List<StructureStart>> the_beyond$seer;
    private ChunkGeneratorStructureState the_beyond$unforeseen;

    /** Jigsaws stay with their chunk, since their seats dodge the others, and so do the rings, whose seed only that state has. */
    private synchronized void the_beyond$makeSeer(RegistryAccess registryAccess, ChunkGeneratorStructureState state,
            StructureManager structureManager, LevelHeightAccessor height, StructureTemplateManager templates) {
        if (the_beyond$seer != null) return;
        Map<Boolean, List<Holder<StructureSet>>> sets = state.possibleStructureSets().stream().collect(Collectors.partitioningBy(
                set -> !(set.value().placement() instanceof ConcentricRingsStructurePlacement) && set.value().structures().stream()
                        .noneMatch(entry -> entry.structure().value() instanceof JigsawStructure)));
        ChunkGeneratorStructureState fixed = ChunkGeneratorStructureState.createForFlat(
                state.randomState(), state.getLevelSeed(), getBiomeSource(), sets.get(true).stream());
        the_beyond$unforeseen = sets.get(false).stream()
                .anyMatch(set -> set.value().placement() instanceof ConcentricRingsStructurePlacement) ? state
                : ChunkGeneratorStructureState.createForFlat(
                        state.randomState(), state.getLevelSeed(), getBiomeSource(), sets.get(false).stream());
        var biomes = registryAccess.registryOrThrow(Registries.BIOME);
        LevelHeightAccessor bounds = LevelHeightAccessor.create(height.getMinBuildHeight(), height.getHeight());
        the_beyond$seer = pos -> {
            if (fixed.possibleStructureSets().stream()
                    .noneMatch(set -> set.value().placement().isStructureChunk(fixed, pos.x, pos.z))) return List.of();
            ProtoChunk aside = new ProtoChunk(pos, UpgradeData.EMPTY, bounds, biomes, null);
            FORESEEING.set(true);
            try {
                super.createStructures(registryAccess, fixed, structureManager, aside, templates);
            } finally {
                FORESEEING.set(false);
            }
            return aside.getAllStarts().values().stream().filter(StructureStart::isValid).toList();
        };
    }

    /** Nothing is foreseen while already foreseeing, since a structure that wraps a jigsaw would ask forever. */
    List<BeyondStructureArbiter.Contender> the_beyond$foresee(ChunkPos pos) {
        if (the_beyond$seer == null || FORESEEING.get()) return List.of();
        List<BeyondStructureArbiter.Contender> known = the_beyond$foreseen.get(pos.toLong());
        if (known != null) return known;
        List<StructureStart> starts = the_beyond$seer.apply(pos);
        if (the_beyond$foreseen.size() >= FORESEEN_CAP) {
            the_beyond$foreseen.clear();
            the_beyond$unborn.clear();
        }
        known = starts.stream().map(BeyondStructureArbiter.Contender::frozen).toList();
        if (!starts.isEmpty()) the_beyond$unborn.put(pos.toLong(), starts);
        the_beyond$foreseen.put(pos.toLong(), known);
        return known;
    }

    /** Building a start can move its pieces, so the chunk takes the ones already made for it, and only once. */
    private void the_beyond$takeForeseen(ChunkAccess chunk) {
        ChunkPos pos = chunk.getPos();
        if (the_beyond$foresee(pos).isEmpty()) return;
        List<StructureStart> starts = the_beyond$unborn.remove(pos.toLong());
        for (StructureStart start : starts != null ? starts : the_beyond$seer.apply(pos)) {
            chunk.setStartForStructure(start.getStructure(), start);
        }
    }

    @Override
    public void createStructures(RegistryAccess registryAccess, ChunkGeneratorStructureState structureState, StructureManager structureManager, ChunkAccess chunk, StructureTemplateManager structureTemplateManager) {
        computeNoisesIfNotPresent(structureState.getLevelSeed());
        BeyondTerrainStateInternal.setDimBounds(chunk.getMinBuildHeight(), chunk.getMaxBuildHeight());
        the_beyond$templateManager = structureTemplateManager;
        boolean foresees = BeyondTerrainState.isActive();
        if (foresees) {
            the_beyond$makeSeer(registryAccess, structureState, structureManager, chunk, structureTemplateManager);
            the_beyond$takeForeseen(chunk);
        }
        super.createStructures(registryAccess, foresees ? the_beyond$unforeseen : structureState,
                structureManager, chunk, structureTemplateManager);

        if (BeyondTerrainState.isActive()) {
            var startReg = registryAccess.registryOrThrow(Registries.STRUCTURE);
            for (var e : chunk.getAllStarts().entrySet()) {
                if (e.getValue() != null && e.getValue().isValid()) {
                    BeyondForeignStructureProfiles.markSessionStart(startReg.getKey(e.getKey()), e.getValue().getChunkPos().toLong());
                }
            }
            BeyondStructureArbiter.arbitrateBirth(chunk, this, startReg);
        }

        // vanilla references starts only within 8 chunks, so the mask is seeded here or a far arm cuts straight
        if (BeyondTerrainState.isActive()) {
            try {
                var structReg = registryAccess.registryOrThrow(Registries.STRUCTURE);
                for (StructureStart start : chunk.getAllStarts().values()) {
                    if (start == null || !start.isValid()) continue;
                    if (the_beyond$carver.the_beyond$maskCache.containsKey(start)) continue;
                    ResourceLocation key = structReg.getKey(start.getStructure());
                    StructureIntegrationProfile profile = BeyondForeignStructureProfiles.resolve(start.getStructure(), key);
                    if (profile == null || !profile.carve()) continue;      // only carve structures need far reach
                    boolean layerDistributed = AutoHostWarmUp.layerDistributed(key, start, getBiomeSource().possibleBiomes());
                    boolean floater = profile.anchor() == StructureIntegrationProfile.Anchor.FLOATING
                            || BeyondForeignStructureProfiles.isAutoFloatCarved(key);
                    boolean distributed = layerDistributed
                            || BeyondForeignStructureProfiles.isAutoSeatedProjected(key);
                    boolean seated = !floater
                            && (distributed || profile.anchor() == StructureIntegrationProfile.Anchor.SEATED);
                    // built exactly as the carve builds it, the cache keeps the first mask so nothing left out here comes back
                    CarveMask m = the_beyond$carver.the_beyond$buildMask(start, seated, distributed, layerDistributed,
                            profile.flushTolerance(), profile.connectDetached());
                    m.carveOnly = BeyondForeignStructureProfiles.isEmbedded(key);
                    m.hugTerrain = BeyondForeignStructureProfiles.isHugTerrain(key);
                    m.basePedestal = BeyondStructureCarver.the_beyond$pedestal(profile, key, structReg, start);
                    m.floating = floater;
                    m.structureKey = key;
                    the_beyond$carver.the_beyond$maskCache.put(start, m);
                    if (distributed && BeyondGenDiagnostics.TRACE
                            && BeyondGenDiagnostics.loggedFootingSuppressed.add(System.identityHashCode(start))
                            && BeyondGenDiagnostics.loggedFootingSuppressed.size() <= 40) {
                        com.thebeyond.TheBeyond.LOGGER.debug(
                                "[Beyond] {} @chunk [{},{}] DISTRIBUTED ({}): footing-only seat on the start footprint {}",
                                key, start.getChunkPos().x, start.getChunkPos().z,
                                layerDistributed ? "layer re-anchored" : "topmost-projected",
                                m.baseBox == null ? "<none>" : ("[" + m.baseBox.minX() + "," + m.baseBox.minZ() + ".." + m.baseBox.maxX() + "," + m.baseBox.maxZ() + "]"));
                    }
                }
            } catch (Throwable ignored) {
                // a seed miss only falls back to the discovery by references, which covers the near chunks
            }
        }
    }

    @Override
    public CompletableFuture<ChunkAccess> createBiomes(RandomState randomState, Blender blender, StructureManager structureManager, ChunkAccess chunk) {
        computeNoisesIfNotPresent(randomState);
        BeyondTerrainStateInternal.setDimBounds(chunk.getMinBuildHeight(), chunk.getMaxBuildHeight());
        return super.createBiomes(randomState, blender, structureManager, chunk);
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types heightmapType, LevelHeightAccessor level, RandomState randomState) {
        computeNoisesIfNotPresent(randomState);
        BeyondTerrainStateInternal.setDimBounds(level.getMinBuildHeight(), level.getMaxBuildHeight());
        float distanceFromOrigin = (float) Math.sqrt((double) x * x + (double) z * z);

        ColumnScratch scratch = SCRATCH.get();
        initColumnScratch(x, z, distanceFromOrigin, scratch);

        // scanTop must track generateEndTerrain's fill range (dimMaxY-33), since an island layer can sit anywhere below it.
        int scanTop = level.getMaxBuildHeight() - 33;
        for (int y = scanTop; y >= level.getMinBuildHeight(); y--) {
            if (isSolidTerrainScratch(y, scratch)) {
                return y;
            }
        }

        return level.getMinBuildHeight();
    }
    @Override
    public int getFirstFreeHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        computeNoisesIfNotPresent(random);
        return Math.max(this.getBaseHeight(x, z, type, level, random), level.getMinBuildHeight());
    }

    @Override
    public int getMinY() {
        return 10;
    }

    // density callers must pass wrapped coords or streaks appear past 500k, the biome source passes grid coords
    public static double getHorizontalBaseScale(int x, int z) {
        return getHorizontalBaseScale(x, z, globalHOffsetNoise);
    }
    public static double getHorizontalBaseScale(int x, int z, PerlinSimplexNoise noise) {
        double nx = x * 0.000001;
        double nz = z * 0.000001;
        if (hScaleLocalWrap) {
            return globalNoiseOffsetLocalWrap(0.005, 0.015, HSCALE_LOCAL_WRAP_RANGE, x, z, noise);
        }
        if (hScaleDistanceAdaptive) {
            return globalNoiseOffsetDistanceAdaptive(0.005, 0.015, HSCALE_REF_RADIUS, x, z, noise);
        }
        if (hScaleUseHashNoise) {
            HashSimplexNoise hashNoise = biomeSimplexNoise;
            if (hashNoise != null) {
                double v = hashNoise.getValue(nx, nz);
                return 0.005 + (0.015 - 0.005) * ((v + 1.0) * 0.5);
            }
        }
        if (hScaleBlur3x3) {
            return globalNoiseOffsetBlur3x3(0.005, 0.015, nx, nz, noise);
        }
        if (hScaleMultirotation) {
            return globalNoiseOffsetMultirotation(0.005, 0.015, nx, nz, noise);
        }
        return globalNoiseOffset(0.005, 0.015, nx, nz, noise);
    }

    public static double getVerticalBaseScale(int x, int z) {
        return getVerticalBaseScale(x, z, globalVOffsetNoise);
    }
    public static double getVerticalBaseScale(int x, int z, PerlinSimplexNoise noise) {
        return globalNoiseOffset(0.005, 0.015, x * 0.00001, z * 0.00001, noise);
    }

    @VisibleForTesting
    static volatile Double cycleHeightOverride = null;

    @VisibleForTesting
    static volatile double cycleHeightFrequencyMultiplier = 1.0;

    @VisibleForTesting
    static volatile boolean wrapDisabled = false;

    @VisibleForTesting
    static volatile boolean warpDisabled = false;

    @VisibleForTesting
    static volatile Double hScaleOverride = null;

    @VisibleForTesting
    static volatile Double vScaleOverride = null;

    @VisibleForTesting
    static volatile boolean hScaleMultirotation = false;

    @VisibleForTesting
    static volatile boolean hScaleUseHashNoise = false;

    @VisibleForTesting
    static volatile boolean hScaleBlur3x3 = false;

    @VisibleForTesting
    static final double HSCALE_REF_RADIUS = 100_000.0;

    @VisibleForTesting
    static volatile boolean hScaleDistanceAdaptive = false;

    @VisibleForTesting
    static final int HSCALE_LOCAL_WRAP_RANGE = 50_000;

    @VisibleForTesting
    static volatile boolean hScaleLocalWrap = false;

    @VisibleForTesting
    static volatile boolean useIslandEnvelope = false;

    @VisibleForTesting
    static volatile double islandEnvelopeHScale = 0.010;

    @VisibleForTesting
    static volatile double envelopeLow  = 0.5;
    @VisibleForTesting
    static volatile double envelopeHigh = 1.5;

    @VisibleForTesting
    static volatile double envelopeScale = 5e-7;

    public static double getIslandEnvelope(int x, int z) {
        PerlinSimplexNoise noise = globalHOffsetNoise;
        if (noise == null) return 1.0;
        double nx = x * envelopeScale;
        double nz = z * envelopeScale;
        double v = noise.getValue(nx, nz, false);
        return envelopeLow + (envelopeHigh - envelopeLow) * ((v + 1.0) * 0.5);
    }

    // blending bands of fixed frequency removes the X*dh/dX streaks, and the smoothstep hides the seams between them
    private static final int BB_BAND_COUNT = 17;
    private static final double[] BB_BAND_FREQUENCIES = new double[BB_BAND_COUNT];
    private static final double BB_LOG_H_MIN;
    private static final double BB_INV_LOG_STEP;

    static {
        double logMin = Math.log(0.005);
        double logMax = Math.log(0.015);
        BB_LOG_H_MIN    = logMin;
        BB_INV_LOG_STEP = (BB_BAND_COUNT - 1) / (logMax - logMin);
        double step = (logMax - logMin) / (BB_BAND_COUNT - 1);
        for (int i = 0; i < BB_BAND_COUNT; i++) {
            BB_BAND_FREQUENCIES[i] = Math.exp(logMin + i * step);
        }
    }

    @VisibleForTesting
    static volatile boolean useBandBlend = true;

    static void computeBBState(double[] hScales, int[] bbLoIdx, double[] bbT) {
        double frequencyMult = 1.0;
        for (int k = 0; k < NUM_OCTAVES; k++) {
            double hBaseTarget = hScales[k] / frequencyMult;

            double fIdx = (Math.log(hBaseTarget) - BB_LOG_H_MIN) * BB_INV_LOG_STEP;
            int lo;
            double t;
            if (fIdx <= 0.0) {
                lo = 0;
                t = 0.0;
            } else if (fIdx >= BB_BAND_COUNT - 1) {
                lo = BB_BAND_COUNT - 2;
                t = 1.0;
            } else {
                lo = (int) fIdx;
                t = fIdx - lo;
            }

            bbLoIdx[k] = lo;
            bbT[k] = t * t * (3.0 - 2.0 * t);

            frequencyMult *= LACUNARITY;
        }
    }

    public static double getCycleHeight(int x, int z) {
        Double override = cycleHeightOverride;
        if (override != null) return override;
        return getCycleHeight(x, z, globalCOffsetNoise);
    }
    public static double getCycleHeight(int x, int z, PerlinSimplexNoise noise) {
        Double override = cycleHeightOverride;
        if (override != null) return override;
        // Period 1M blocks keeps cyclicDensity's divisor discontinuities from piling up in one scene.
        double freq = 0.00005 * cycleHeightFrequencyMultiplier;
        return globalNoiseOffset(5, 100, x * freq, z * freq, noise);
    }


    public static double getThreshold(int x, int z, float distanceFromOrigin) {
        double baseThreshold = globalNoiseOffset(0.01, 0.6, x * 0.0002, z * 0.0002, globalCOffsetNoise);

        float innerTaperEnd = 100f;
        float outerTaperStart = 700f;
        float outerTaperEnd = 750f;

        if (distanceFromOrigin > innerTaperEnd && distanceFromOrigin < outerTaperStart) {
            return 1.0;
        }
        else if (distanceFromOrigin >= outerTaperStart && distanceFromOrigin <= outerTaperEnd) {
            float progress = (distanceFromOrigin - outerTaperStart) / (outerTaperEnd - outerTaperStart);
            double taperValue = 0.59 * (1.0 - progress);

            return baseThreshold + taperValue;
        }
        else {
            return baseThreshold;
        }
    }

    public static double getTerrainDensity(int globalX, int globalY, int globalZ) {
        return getTerrainDensity(globalX, globalY, globalZ, activeTerrainParams)
                - MAX_NOISE * BeyondClearings.strengthAt(globalX, globalY, globalZ);
    }

    public static double getTerrainDensity(int globalX, int globalY, int globalZ, BeyondTerrainParams paramsOverride) {
        PerlinSimplexNoise hNoise = globalHOffsetNoise;
        PerlinSimplexNoise vNoise = globalVOffsetNoise;
        PerlinSimplexNoise cNoise = globalCOffsetNoise;

        double[] hScales = new double[NUM_OCTAVES];
        double[] vScales = new double[NUM_OCTAVES];
        int[] wrappedXs = new int[NUM_OCTAVES];
        int[] wrappedZs = new int[NUM_OCTAVES];
        computeOctaveFields(globalX, globalZ, paramsOverride,
                hScales, vScales, wrappedXs, wrappedZs, hNoise, vNoise);

        if (useIslandEnvelope) {
            double h = islandEnvelopeHScale;
            double freq = 1.0;
            for (int k = 0; k < NUM_OCTAVES; k++) {
                hScales[k] = h * freq;
                freq *= LACUNARITY;
            }
        }

        double cycleHeight = getCycleHeight(wrappedXs[0], wrappedZs[0], cNoise);

        double density = getTerrainDensity(globalY, hScales, vScales, cycleHeight, wrappedXs, wrappedZs);

        if (useIslandEnvelope) {
            density *= getIslandEnvelope(globalX, globalZ);
        }

        return density;
    }

    public static double getTerrainDensity(
            int globalY,
            double[] hScales,
            double[] vScales,
            double cycleHeight,
            int[] wrappedXs,
            int[] wrappedZs) {
        final int dimMinY = BeyondTerrainState.getDimMinY();
        final int dimMaxY = BeyondTerrainState.getDimMaxY();
        if (useBandBlend) {
            int[] bbLoIdx = new int[NUM_OCTAVES];
            double[] bbT = new double[NUM_OCTAVES];
            computeBBState(hScales, bbLoIdx, bbT);
            return getTerrainDensity(globalY, hScales, vScales, cycleHeight,
                    wrappedXs, wrappedZs, bbLoIdx, bbT, dimMinY, dimMaxY);
        }
        return getTerrainDensity(globalY, hScales, vScales, cycleHeight,
                wrappedXs, wrappedZs, null, null, dimMinY, dimMaxY);
    }

    public static double getTerrainDensity(
            int globalY,
            double[] hScales,
            double[] vScales,
            double cycleHeight,
            int[] wrappedXs,
            int[] wrappedZs,
            int[] bbLoIdx,
            double[] bbT,
            int dimMinY,
            int dimMaxY) {
        int shiftedY = globalY + TERRAIN_Y_OFFSET;
        double normalizedNoise = computeNormalizedNoise(shiftedY, hScales, vScales, wrappedXs, wrappedZs, bbLoIdx, bbT);
        double densityModifier = cyclicDensity(shiftedY, cycleHeight);
        return edgeGradient(shiftedY, normalizedNoise * densityModifier, dimMinY, dimMaxY);
    }

    static double computeNormalizedNoise(int shiftedY, double[] hScales, double[] vScales,
            int[] wrappedXs, int[] wrappedZs, int[] bbLoIdx, double[] bbT) {
        HashSimplexNoise noise = simplexNoise;

        double noiseValue = 0.0;
        double amplitude = 1.0;
        double maxAmplitude = 0.0;

        if (useBandBlend) {
            double frequencyMult = 1.0;

            for (int octave = 0; octave < NUM_OCTAVES; octave++) {
                double vScale = vScales[octave];
                double sampleY = shiftedY * vScale;

                int lo = bbLoIdx[octave];
                double tSmooth = bbT[octave];

                double hLo = BB_BAND_FREQUENCIES[lo]     * frequencyMult;
                double hHi = BB_BAND_FREQUENCIES[lo + 1] * frequencyMult;
                double wx = wrappedXs[octave];
                double wz = wrappedZs[octave];
                double sLo = noise.getValue(wx * hLo, sampleY, wz * hLo);
                double sHi = noise.getValue(wx * hHi, sampleY, wz * hHi);
                double octaveNoise = sLo + tSmooth * (sHi - sLo);

                noiseValue += octaveNoise * amplitude;
                maxAmplitude += amplitude;
                amplitude *= PERSISTENCE;
                frequencyMult *= LACUNARITY;
            }
        } else {
            for (int octave = 0; octave < NUM_OCTAVES; octave++) {
                double hScale = hScales[octave];
                double vScale = vScales[octave];

                double sampleX = wrappedXs[octave] * hScale;
                double sampleY = shiftedY * vScale;
                double sampleZ = wrappedZs[octave] * hScale;

                double octaveNoise = noise.getValue(sampleX, sampleY, sampleZ);
                noiseValue += octaveNoise * amplitude;
                maxAmplitude += amplitude;

                amplitude *= PERSISTENCE;
            }
        }

        return noiseValue / maxAmplitude;
    }

    static final double AIR_SENTINEL = Double.NEGATIVE_INFINITY;

    /** The noise is skipped when even its peak misses the threshold, so a cell touched by a beard passes an infinite beardCap. */
    static double terrainDensityOrSkip(int globalY, ColumnScratch s, double cycleHeight, double threshold, double beardCap) {
        int shiftedY = globalY + TERRAIN_Y_OFFSET;
        double ef = edgeGradientFactor(shiftedY, s.dimMinY, s.dimMaxY);
        if (ef <= 0.0) return AIR_SENTINEL;
        double cyc = cyclicDensity(shiftedY, cycleHeight);
        if (ef * cyc * MAX_NOISE + beardCap <= threshold) return AIR_SENTINEL;
        return noiseDensity(shiftedY, s, ef, cyc);
    }

    /** Same as noiseDensity, or AIR_SENTINEL once the octaves left cannot lift the density above limit. */
    static double noiseDensityOrAir(int shiftedY, ColumnScratch s, double ef, double cyc, double limit) {
        if (s.octave0Set) {
            double rise = OCTAVE0_SLOPE * s.vScales[0] * Math.abs(shiftedY - s.octave0Y) + OCTAVE0_SEAMS;
            double peak = (s.octave0Value + rise + REMAINING_AMPLITUDE[0] * OCTAVE_BOUND) / TOTAL_AMPLITUDE;
            if (ef * (peak * cyc) <= limit - 1.0e-9) return AIR_SENTINEL;
        }
        HashSimplexNoise noise = simplexNoise;
        double[] hScales = s.hScales, vScales = s.vScales;
        int[] wrappedXs = s.wrappedXs, wrappedZs = s.wrappedZs;
        double noiseValue = 0.0;
        double amplitude = 1.0;
        double maxAmplitude = 0.0;
        double frequencyMult = 1.0;
        final boolean blend = useBandBlend;
        for (int octave = 0; octave < NUM_OCTAVES; octave++) {
            double sampleY = shiftedY * vScales[octave];
            double octaveNoise;
            if (blend) {
                int lo = s.bbLoIdx[octave];
                double hLo = BB_BAND_FREQUENCIES[lo] * frequencyMult;
                double hHi = BB_BAND_FREQUENCIES[lo + 1] * frequencyMult;
                double wx = wrappedXs[octave];
                double wz = wrappedZs[octave];
                double sLo = noise.getValue(wx * hLo, sampleY, wz * hLo);
                double sHi = noise.getValue(wx * hHi, sampleY, wz * hHi);
                octaveNoise = sLo + s.bbT[octave] * (sHi - sLo);
                frequencyMult *= LACUNARITY;
            } else {
                double hScale = hScales[octave];
                octaveNoise = noise.getValue(wrappedXs[octave] * hScale, sampleY, wrappedZs[octave] * hScale);
            }
            noiseValue += octaveNoise * amplitude;
            if (octave == 0) {
                s.octave0Y = shiftedY;
                s.octave0Value = noiseValue;
                s.octave0Set = true;
            }
            maxAmplitude += amplitude;
            amplitude *= PERSISTENCE;
            if (octave < NUM_OCTAVES - 1) {
                double peak = (noiseValue + REMAINING_AMPLITUDE[octave] * OCTAVE_BOUND) / TOTAL_AMPLITUDE;
                if (ef * (peak * cyc) <= limit - 1.0e-9) return AIR_SENTINEL;
            }
        }
        return ef * ((noiseValue / maxAmplitude) * cyc);
    }

    private static double noiseDensity(int shiftedY, ColumnScratch s, double ef, double cyc) {
        double nv = computeNormalizedNoise(shiftedY, s.hScales, s.vScales, s.wrappedXs, s.wrappedZs,
                useBandBlend ? s.bbLoIdx : null, useBandBlend ? s.bbT : null);
        return ef * (nv * cyc);
    }

    public static final class ColumnScratch {
        public final double[] hScales = new double[NUM_OCTAVES];
        public final double[] vScales = new double[NUM_OCTAVES];
        public final int[] wrappedXs = new int[NUM_OCTAVES];
        public final int[] wrappedZs = new int[NUM_OCTAVES];
        public final int[] bbLoIdx = new int[NUM_OCTAVES];
        public final double[] bbT = new double[NUM_OCTAVES];
        public double cycleHeight;
        public double threshold;
        public double islandEnvelope;
        int x;
        int z;
        BeyondClearings.Clearing[] clearings = {};
        public int dimMinY;
        public int dimMaxY;
        int octave0Y;
        double octave0Value;
        boolean octave0Set;
        private int[] solidStamp = new int[0];
        private boolean[] solidMemo = new boolean[0];
        private int stamp;
    }

    static final ThreadLocal<ColumnScratch> SCRATCH =
            ThreadLocal.withInitial(ColumnScratch::new);
    /** Kept distinct from {@link #SCRATCH} so a roof probe never clobbers the hot loop's own column state. */
    static final ThreadLocal<ColumnScratch> PROBE_SCRATCH =
            ThreadLocal.withInitial(ColumnScratch::new);
    private static final ThreadLocal<BlockPos.MutableBlockPos> MUTABLE =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    public static ColumnScratch getColumnScratch() {
        return SCRATCH.get();
    }

    public static void initColumnScratch(int globalX, int globalZ, float distanceFromOrigin, ColumnScratch s) {
        PerlinSimplexNoise hNoise = globalHOffsetNoise;
        PerlinSimplexNoise vNoise = globalVOffsetNoise;
        PerlinSimplexNoise cNoise = globalCOffsetNoise;

        computeOctaveFields(globalX, globalZ, activeTerrainParams,
                s.hScales, s.vScales, s.wrappedXs, s.wrappedZs, hNoise, vNoise);

        if (useIslandEnvelope) {
            double h = islandEnvelopeHScale;
            double freq = 1.0;
            for (int k = 0; k < NUM_OCTAVES; k++) {
                s.hScales[k] = h * freq;
                freq *= LACUNARITY;
            }
        }

        if (useBandBlend) {
            computeBBState(s.hScales, s.bbLoIdx, s.bbT);
        }

        s.cycleHeight = getCycleHeight(s.wrappedXs[0], s.wrappedZs[0], cNoise);
        s.threshold = getThreshold(s.wrappedXs[0], s.wrappedZs[0], distanceFromOrigin);
        s.islandEnvelope = useIslandEnvelope ? getIslandEnvelope(globalX, globalZ) : 1.0;
        s.x = globalX;
        s.z = globalZ;
        s.clearings = BeyondClearings.near(globalX, globalZ);
        s.dimMinY = BeyondTerrainState.getDimMinY();
        s.dimMaxY = BeyondTerrainState.getDimMaxY();
        s.octave0Set = false;
        int span = s.dimMaxY - s.dimMinY + 1;
        if (s.solidStamp.length != span) {
            s.solidStamp = new int[span];
            s.solidMemo = new boolean[span];
            s.stamp = 0;
        }
        if (++s.stamp == 0) {
            java.util.Arrays.fill(s.solidStamp, 0);
            s.stamp = 1;
        }
    }

    public static double getTerrainDensityScratch(int globalY, ColumnScratch s) {
        double density = getTerrainDensity(globalY, s.hScales, s.vScales, s.cycleHeight,
                s.wrappedXs, s.wrappedZs, useBandBlend ? s.bbLoIdx : null,
                useBandBlend ? s.bbT : null, s.dimMinY, s.dimMaxY);
        return density * s.islandEnvelope - clearedDensity(globalY, s);
    }

    private static double clearedDensity(int globalY, ColumnScratch s) {
        return s.clearings.length == 0 ? 0.0 : MAX_NOISE * BeyondClearings.strongest(s.clearings, s.x, globalY, s.z);
    }

    /** Every mutable input of the column fields, so a kept column is reused only while none of them changed. */
    private static final class DensityInputs {
        final Object simplex = simplexNoise, biomeSimplex = biomeSimplexNoise, warpZ = warpZSimplexNoise, h = globalHOffsetNoise,
                v = globalVOffsetNoise, c = globalCOffsetNoise, params = activeTerrainParams, cycle = cycleHeightOverride,
                hScale = hScaleOverride, vScale = vScaleOverride;
        final double cycleFreq = cycleHeightFrequencyMultiplier, envelopeH = islandEnvelopeHScale, envLow = envelopeLow,
                envHigh = envelopeHigh, envScale = envelopeScale;
        final boolean noWrap = wrapDisabled, noWarp = warpDisabled, multirotation = hScaleMultirotation,
                hashH = hScaleUseHashNoise, blur = hScaleBlur3x3, adaptive = hScaleDistanceAdaptive, localWrap = hScaleLocalWrap,
                envelope = useIslandEnvelope, bands = useBandBlend;
        final int minY = BeyondTerrainState.getDimMinY(), maxY = BeyondTerrainState.getDimMaxY();

        boolean current() {
            return simplex == simplexNoise && biomeSimplex == biomeSimplexNoise && warpZ == warpZSimplexNoise
                    && h == globalHOffsetNoise && v == globalVOffsetNoise && c == globalCOffsetNoise && params == activeTerrainParams
                    && cycle == cycleHeightOverride && hScale == hScaleOverride && vScale == vScaleOverride
                    && cycleFreq == cycleHeightFrequencyMultiplier && envelopeH == islandEnvelopeHScale && envLow == envelopeLow
                    && envHigh == envelopeHigh && envScale == envelopeScale && noWrap == wrapDisabled && noWarp == warpDisabled
                    && multirotation == hScaleMultirotation && hashH == hScaleUseHashNoise && blur == hScaleBlur3x3
                    && adaptive == hScaleDistanceAdaptive && localWrap == hScaleLocalWrap && envelope == useIslandEnvelope
                    && bands == useBandBlend && minY == BeyondTerrainState.getDimMinY() && maxY == BeyondTerrainState.getDimMaxY();
        }
    }

    private static final class ColumnMemo {
        final ColumnScratch[] columns = new ColumnScratch[16];
        final long[] keys = new long[16];
        final DensityInputs[] inputs = new DensityInputs[16];
        int next;
    }

    private static volatile DensityInputs densityInputs;
    private static final ThreadLocal<ColumnMemo> COLUMN_MEMO = ThreadLocal.withInitial(ColumnMemo::new);

    /** getTerrainDensity for the biome fill, which reads each column at every quart of height, so its column fields are kept. */
    public static double getTerrainDensityKept(int globalX, int globalY, int globalZ) {
        DensityInputs in = densityInputs;
        if (in == null || !in.current()) densityInputs = in = new DensityInputs();
        ColumnMemo m = COLUMN_MEMO.get();
        long key = ((long) globalX << 32) | (globalZ & 0xFFFFFFFFL);
        for (int i = 0; i < m.keys.length; i++) {
            if (m.inputs[i] == in && m.keys[i] == key) return getTerrainDensityScratch(globalY, m.columns[i]);
        }
        int i = m.next;
        m.next = (i + 1) % m.keys.length;
        if (m.columns[i] == null) m.columns[i] = new ColumnScratch();
        initColumnScratch(globalX, globalZ, (float) Math.sqrt((double) globalX * globalX + (double) globalZ * globalZ), m.columns[i]);
        m.keys[i] = key;
        m.inputs[i] = in;
        return getTerrainDensityScratch(globalY, m.columns[i]);
    }

    public static boolean isSolidTerrainScratch(int globalY, ColumnScratch s) {
        int i = globalY - s.dimMinY;
        if (i < 0 || i >= s.solidStamp.length) return solidTerrainScratch(globalY, s);
        if (s.solidStamp[i] == s.stamp) return s.solidMemo[i];
        boolean solid = solidTerrainScratch(globalY, s);
        s.solidMemo[i] = solid;
        s.solidStamp[i] = s.stamp;
        return solid;
    }

    private static boolean solidTerrainScratch(int globalY, ColumnScratch s) {
        // Where even the noise's peak cannot reach the threshold, the noise is not sampled.
        int shiftedY = globalY + TERRAIN_Y_OFFSET;
        double ef = edgeGradientFactor(shiftedY, s.dimMinY, s.dimMaxY);
        if (ef <= 0.0 || ef * cyclicDensity(shiftedY, s.cycleHeight) * MAX_NOISE * s.islandEnvelope <= s.threshold) return false;
        return getTerrainDensityScratch(globalY, s) > s.threshold;
    }

    public static boolean isSolidTerrain(int globalX, int globalY, int globalZ, float distanceFromOrigin) {
        long packed = computeWrappedCoords(globalX, globalZ);
        int wrappedX = unpackWrappedX(packed);
        int wrappedZ = unpackWrappedZ(packed);
        double threshold = getThreshold(wrappedX, wrappedZ, distanceFromOrigin);
        double density = getTerrainDensity(globalX, globalY, globalZ);

        return density > threshold;
    }

    private static final ThreadLocal<Boolean> BUILDING_BEARD = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public static boolean buildingBeard() {
        return BUILDING_BEARD.get();
    }

    static boolean the_beyond$onlySubtractive(List<CarveMask> masks) {
        for (int mi = 0; mi < masks.size(); mi++) {
            CarveMask cm = masks.get(mi);
            if (!cm.carveOnly || cm.basePedestal) return false;
        }
        return true;
    }

    @Override
    public void createReferences(WorldGenLevel level, StructureManager structureManager, ChunkAccess chunk) {
        super.createReferences(level, structureManager, chunk);
        if (BeyondTerrainState.isActive()) BeyondStructureArbiter.arbitrate(level, chunk, the_beyond$knownStarts());
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState randomState, StructureManager structureManager, ChunkAccess chunk) {
        computeNoisesIfNotPresent(randomState);
        BeyondTerrainStateInternal.setDimBounds(chunk.getMinBuildHeight(), chunk.getMaxBuildHeight());
        return CompletableFuture.supplyAsync(() -> {
            ChunkPos chunkPos = chunk.getPos();
            int startX = chunkPos.getMinBlockX();
            int startZ = chunkPos.getMinBlockZ();

            Beardifier beard;
            BUILDING_BEARD.set(Boolean.TRUE);
            try {
                beard = Beardifier.forStructuresInChunk(structureManager, chunkPos);
            } finally {
                BUILDING_BEARD.set(Boolean.FALSE);
            }
            boolean beardEmpty = BeardSkip.empty(beard);
            List<CarveMask> carveMasks = the_beyond$collectCarveMasks(structureManager, chunkPos);

            // A Beardifier lift or carve mask can make a gap cell solid, so each cell bounds the noise by its own lifts.
            double chunkBeardCap = Double.POSITIVE_INFINITY;
            if (the_beyond$onlySubtractive(carveMasks)
                    && !structureManager.startsForStructure(chunkPos,
                            p -> p.terrainAdaptation() != TerrainAdjustment.NONE).iterator().hasNext()) {
                chunkBeardCap = 0.0;
            }

            long t0 = carveMasks.isEmpty() ? 0L : System.nanoTime();
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int globalX = startX + x;
                    int globalZ = startZ + z;

                    float distanceFromOrigin = (float) Math.sqrt((double) globalX * globalX + (double) globalZ * globalZ);

                    if (distanceFromOrigin <= islandRadius + 50) {
                        generateMainIsland(chunk, globalX, globalZ, islandRadius);
                    }

                    else if (distanceFromOrigin >= 650) {
                      generateEndTerrain(chunk, globalX, globalZ, distanceFromOrigin, beard, carveMasks, chunkBeardCap, beardEmpty);
                    }
                }
            }
            if (!carveMasks.isEmpty()) BeyondGenDiagnostics.carveChunkDone(System.nanoTime() - t0);

            return chunk;
        });
    }

    private void generateMainIsland(ChunkAccess chunk, int globalX, int globalZ, double islandRadius) {
        BlockPos.MutableBlockPos mutable = MUTABLE.get();

        for (int y = 0; y <= 40; y++) {
            if (isMainIslandRock(globalX, y, globalZ, islandRadius + 50)) {
                chunk.setBlockState(mutable.set(globalX, y + 20, globalZ), Blocks.END_STONE.defaultBlockState(), false);
            }
        }
    }

    private static boolean isMainIslandRock(int globalX, int y, int globalZ, double islandRadius) {
        double noiseValue = simplexNoise.getValue(globalX * 0.03, y * 0.1, globalZ * 0.03);
        double noiseOctave = simplexNoise.getValue(globalX * 0.1, y * 0.1, globalZ * 0.1);

        double finalNoise = noiseValue + noiseOctave * 0.2f;
        float threshold = y > 37 ? 1 - ((y - 37) / 3f) : y / 35f;

        return (double) globalX * globalX + (double) y * y + (double) globalZ * globalZ <= islandRadius * islandRadius * (0.5 + 0.5 * finalNoise) * threshold;
    }

    private void generateFarlands(ChunkAccess chunk, int globalX, int globalZ) {

    }

    private void generateEndTerrain(ChunkAccess chunk, int globalX, int globalZ, float distanceFromOrigin, Beardifier beard, List<CarveMask> carveMasks, double beardCap, boolean beardEmpty) {
        ColumnScratch s = SCRATCH.get();
        initColumnScratch(globalX, globalZ, distanceFromOrigin, s);
        double cycleHeight = s.cycleHeight;
        double baseThreshold = s.threshold;

        BlockPos.MutableBlockPos mutable = MUTABLE.get();

        final int dimMinY = BeyondTerrainState.getDimMinY();
        final int dimMaxY = BeyondTerrainState.getDimMaxY();
        final boolean bb = useBandBlend;
        final int[] bbLo = bb ? s.bbLoIdx : null;
        final double[] bbT = bb ? s.bbT : null;
        final BeardCtx bc = new BeardCtx();
        bc.x = globalX;
        bc.z = globalZ;
        long tb = carveMasks.isEmpty() ? 0L : System.nanoTime();
        final BeyondStructureCarver.ColumnCarveState carve =
                BeyondStructureCarver.beginColumn(carveMasks, globalX, globalZ, s);
        if (!carveMasks.isEmpty()) BeyondGenDiagnostics.BEGIN_NANOS.add(System.nanoTime() - tb);
        BeyondStructureCarver.the_beyond$logCeilApron();
        BeyondStructureCarver.the_beyond$logCarveBranches();
        BeyondStructureCarver.the_beyond$logRim();
        // A crashed ship gets no beard_thin lift over its hull, so the island buries it instead of raising a platform.
        boolean suppressBeard = false;
        for (int mi = 0; mi < carveMasks.size(); mi++) {
            CarveMask m = carveMasks.get(mi);
            if (m.carveOnly && globalX >= m.oX - 16 && globalX < m.oX + m.w + 16
                    && globalZ >= m.oZ - 16 && globalZ < m.oZ + m.d + 16) { suppressBeard = true; break; }
        }
        final int loopStart = dimMinY + 33;
        final int loopEnd = dimMaxY - 32;
        final boolean noBeard = suppressBeard || beardEmpty;
        final java.util.function.IntToDoubleFunction beardAt =
                yy -> { if (noBeard) return 0.0; bc.y = yy; return Math.max(0.0, beard.compute(bc)); };
        for (int y = loopStart; y < loopEnd; y++) {
            if (the_beyond$placesStoneAt(y, s, cycleHeight, baseThreshold, beardCap, beardAt, carve))
                chunk.setBlockState(mutable.set(globalX, y, globalZ), Blocks.END_STONE.defaultBlockState(), false);
        }
    }

    static boolean the_beyond$placesStoneAt(int y, ColumnScratch s, double cycleHeight, double baseThreshold,
            double beardCap, java.util.function.IntToDoubleFunction beardAt,
            BeyondStructureCarver.ColumnCarveState carve) {
        boolean placed = the_beyond$placesStoneCore(y, s, cycleHeight, baseThreshold + clearedDensity(y, s),
                beardCap, beardAt, carve);
        if (placed && carve != null) carve.notePlaced(y);
        return placed;
    }

    private static boolean the_beyond$placesStoneCore(int y, ColumnScratch s, double cycleHeight, double baseThreshold,
            double beardCap, java.util.function.IntToDoubleFunction beardAt,
            BeyondStructureCarver.ColumnCarveState carve) {
        return the_beyond$placesStoneBase(y, s, cycleHeight, baseThreshold, beardCap, beardAt, carve)
                || (carve != null && carve.liftKeeps(y) && the_beyond$liftedSolid(y, s, cycleHeight, baseThreshold, carve));
    }

    /** The island's density read the lift lower down, so its relief rises whole and only a hard clear removes it. */
    private static boolean the_beyond$liftedSolid(int y, ColumnScratch s, double cycleHeight, double threshold,
            BeyondStructureCarver.ColumnCarveState carve) {
        double ys = y - carve.liftL;
        int y0 = (int) Math.floor(ys);
        double fr = ys - y0;
        double d = (1.0 - fr) * the_beyond$islandDensity(y0, s, cycleHeight) + fr * the_beyond$islandDensity(y0 + 1, s, cycleHeight);
        if (d <= threshold) return false;
        return !(carve.inCarveBand(y) && !carve.pedestalBandAt(y) && carve.carvePenaltyAt(y, s) == Double.POSITIVE_INFINITY);
    }

    private static double the_beyond$islandDensity(int globalY, ColumnScratch s, double cycleHeight) {
        int shiftedY = globalY + TERRAIN_Y_OFFSET;
        double ef = edgeGradientFactor(shiftedY, s.dimMinY, s.dimMaxY);
        return ef <= 0.0 ? 0.0 : noiseDensity(shiftedY, s, ef, cyclicDensity(shiftedY, cycleHeight));
    }

    private static boolean the_beyond$placesStoneBase(int y, ColumnScratch s, double cycleHeight, double baseThreshold,
            double beardCap, java.util.function.IntToDoubleFunction beardAt,
            BeyondStructureCarver.ColumnCarveState carve) {
        if (carve != null && carve.foundationOrLipFillAt(y)) return true;
        double density, beardDelta, baseBeardDelta;
        if (beardCap == Double.POSITIVE_INFINITY) {
            int shiftedY = y + TERRAIN_Y_OFFSET;
            double ef = edgeGradientFactor(shiftedY, s.dimMinY, s.dimMaxY);
            if (ef <= 0.0) return false;
            beardDelta = beardAt.applyAsDouble(y);
            baseBeardDelta = carve != null ? carve.baseBeardDeltaAt(y) : 0.0;
            double cyc = cyclicDensity(shiftedY, cycleHeight);
            // Summed in the order of the density below, so rounding cannot pass a cell this bound skips.
            if (ef * cyc * MAX_NOISE + beardDelta + baseBeardDelta <= baseThreshold) return false;
            density = noiseDensityOrAir(shiftedY, s, ef, cyc, baseThreshold - beardDelta - baseBeardDelta);
            if (density == AIR_SENTINEL) return false;
        } else {
            int shiftedY = y + TERRAIN_Y_OFFSET;
            double ef = edgeGradientFactor(shiftedY, s.dimMinY, s.dimMaxY);
            if (ef <= 0.0) return false;
            double cyc = cyclicDensity(shiftedY, cycleHeight);
            if (ef * cyc * MAX_NOISE + beardCap <= baseThreshold) return false;
            beardDelta = beardAt.applyAsDouble(y);
            baseBeardDelta = carve != null ? carve.baseBeardDeltaAt(y) : 0.0;
            density = noiseDensityOrAir(shiftedY, s, ef, cyc, baseThreshold - beardDelta - baseBeardDelta);
            if (density == AIR_SENTINEL) return false;
        }
        double finalDensity = density + beardDelta + baseBeardDelta;
        if (finalDensity <= baseThreshold) return false;

        if (carve != null && carve.inCarveBand(y) && !carve.pedestalBandAt(y)) {
            double penalty = carve.carvePenaltyAt(y, s);
            if (penalty == Double.POSITIVE_INFINITY) return false;
            // Skirt never cuts a cell any beard fills, or it would carve holes into a beard-lifted ground connection.
            if (penalty > 0.0 && baseBeardDelta <= 0.0 && beardDelta <= 0.0) {
                finalDensity -= penalty;
                return finalDensity > baseThreshold;
            }
        }
        return true;
    }

    /** Per-column union scratch, thread-local and grown on demand so the hot loop allocates nothing after warm-up. */
    static final class CarveBits {
        int[] dxz = new int[512], lo = new int[512], hi = new int[512], gLo = new int[512];
        boolean[] seat = new boolean[512], filled = new boolean[512], dist = new boolean[512], base = new boolean[512];
        CarveMask[] mask = new CarveMask[512];
        int[] d3 = new int[512];
        int[] baseNat = new int[512], baseFloor = new int[512];
        int[] d2 = new int[512];
        int[] colX = new int[512], colZ = new int[512];
        boolean[] buriedAbove = new boolean[512];
        boolean[] corr = new boolean[512];
        boolean[] fly = new boolean[512];
        boolean[] hug = new boolean[512];
        int[] capTop = new int[512];
        void ensure(int cap) {
            if (cap <= dxz.length) return;
            int c = Math.max(cap, dxz.length * 2);
            dxz = java.util.Arrays.copyOf(dxz, c); lo = java.util.Arrays.copyOf(lo, c); hi = java.util.Arrays.copyOf(hi, c);
            gLo = java.util.Arrays.copyOf(gLo, c); seat = java.util.Arrays.copyOf(seat, c); filled = java.util.Arrays.copyOf(filled, c);
            dist = java.util.Arrays.copyOf(dist, c); base = java.util.Arrays.copyOf(base, c);
            mask = java.util.Arrays.copyOf(mask, c); d3 = java.util.Arrays.copyOf(d3, c);
            baseNat = java.util.Arrays.copyOf(baseNat, c); baseFloor = java.util.Arrays.copyOf(baseFloor, c);
            d2 = java.util.Arrays.copyOf(d2, c);
            colX = java.util.Arrays.copyOf(colX, c); colZ = java.util.Arrays.copyOf(colZ, c);
            buriedAbove = java.util.Arrays.copyOf(buriedAbove, c);
            corr = java.util.Arrays.copyOf(corr, c);
            fly = java.util.Arrays.copyOf(fly, c);
            hug = java.util.Arrays.copyOf(hug, c);
            capTop = java.util.Arrays.copyOf(capTop, c);
        }
    }
    static final ThreadLocal<CarveBits> CARVE_BITS = ThreadLocal.withInitial(CarveBits::new);

    /** Per-column occupancy of the real footprint, not the box, so clearing never cuts a cube around a sparse structure. */
    public static final class CarveMask {
        final int oX, oZ, w, d;
        final long[] occ;
        final int gLo, gHi;
        final short[] colLoOff, colHiOff;
        final long[] filledOcc;
        final boolean seated;
        final boolean distributed;
        final boolean layerDistributed;
        final int foundationDepth;
        final int filledHoles;
        final byte[] dt3;
        final int dt3OX, dt3OZ, dt3W, dt3D, dt3YLo, dt3Layers;
        final BoundingBox baseBox;
        boolean carveOnly;
        boolean hugTerrain;
        boolean basePedestal;
        @org.jetbrains.annotations.Nullable ResourceLocation structureKey;
        volatile boolean planKeptOutLogged;
        boolean floating;
        int pedLoY = Integer.MAX_VALUE;
        int[] boxTop;
        int[] boxBot;
        boolean hasBoxAt(int x, int z) {
            if (boxTop == null) return false;
            int i = x - oX, j = z - oZ;
            if (i < 0 || i >= w || j < 0 || j >= d) return false;
            return boxTop[i + j * w] != Integer.MIN_VALUE;
        }
        /** A piece with a floor of its own keeps that height above gLo plus 1, since 0 means the start piece's floor. */
        short[] floorOff;
        int floorFor(int x, int z, boolean base) {
            int seat = baseBox.minY();
            if (base || hugTerrain || floorOff == null) return seat;
            int i = x - oX, j = z - oZ;
            if (i < 0 || i >= w || j < 0 || j >= d) return seat;
            int f = floorOff[i + j * w];
            return f == 0 ? seat : gLo + f - 1;
        }
        boolean hasOwnFloor(int x, int z) {
            if (hugTerrain || floorOff == null) return false;
            int i = x - oX, j = z - oZ;
            return i >= 0 && i < w && j >= 0 && j < d && floorOff[i + j * w] != 0;
        }
        int[] roomRoof;
        int roomRoofAt(int x, int z) {
            if (roomRoof == null) return Integer.MIN_VALUE;
            int i = x - oX, j = z - oZ;
            return i >= 0 && i < w && j >= 0 && j < d ? roomRoof[i + j * w] : Integer.MIN_VALUE;
        }
        /** The lift stays out of these piece boxes, but a buried piece is not among them since its margin is ground. */
        int[] liftBoxTop, liftBoxBot;
        boolean insideLiftBoxAt(int x, int y, int z) {
            if (liftBoxTop == null) return insideBoxAt(x, y, z);
            int i = x - oX, j = z - oZ;
            if (i < 0 || i >= w || j < 0 || j >= d) return false;
            int c = i + j * w;
            return liftBoxTop[c] != Integer.MIN_VALUE && y >= liftBoxBot[c] && y <= liftBoxTop[c];
        }
        it.unimi.dsi.fastutil.longs.LongOpenHashSet buriedInterior;
        boolean inBuriedInterior(int x, int y, int z) {
            return buriedInterior != null && buriedInterior.contains(net.minecraft.core.BlockPos.asLong(x, y, z));
        }
        /** Each piece keeps its box here, since the spans per column merge boxes stacked on different islands into one pillar. */
        BoundingBox[] pieceBoxes;
        boolean insideBoxAt(int x, int y, int z) {
            if (boxTop == null) return false;
            int i = x - oX, j = z - oZ;
            if (i < 0 || i >= w || j < 0 || j >= d) return false;
            int c = i + j * w;
            return boxTop[c] != Integer.MIN_VALUE && y >= boxBot[c] && y <= boxTop[c];
        }

        boolean pieceUnderStart(int x, int z) {
            if (boxBot == null || baseBox == null) return true;
            int i = x - oX, j = z - oZ;
            if (i < 0 || i >= w || j < 0 || j >= d) return false;
            int c = i + j * w;
            return boxTop[c] != Integer.MIN_VALUE && boxBot[c] < baseBox.minY();
        }
        long[] corridorOcc;
        int[] wallLo;
        CarveMask(int oX, int oZ, int w, int d, long[] occ, short[] colLoOff, short[] colHiOff,
                  long[] filledOcc, int gLo, int gHi, boolean seated, boolean distributed, boolean layerDistributed, int foundationDepth, int filledHoles,
                  byte[] dt3, int dt3OX, int dt3OZ, int dt3W, int dt3D, int dt3YLo, int dt3Layers, BoundingBox baseBox) {
            this.oX = oX; this.oZ = oZ; this.w = w; this.d = d; this.occ = occ;
            this.colLoOff = colLoOff; this.colHiOff = colHiOff; this.filledOcc = filledOcc;
            this.gLo = gLo; this.gHi = gHi; this.seated = seated; this.distributed = distributed; this.layerDistributed = layerDistributed; this.foundationDepth = foundationDepth;
            this.filledHoles = filledHoles;
            this.dt3 = dt3; this.dt3OX = dt3OX; this.dt3OZ = dt3OZ; this.dt3W = dt3W; this.dt3D = dt3D; this.dt3YLo = dt3YLo; this.dt3Layers = dt3Layers;
            this.baseBox = baseBox;
        }
        boolean inBaseFootprint(int x, int z) {
            if (baseBox == null) return false;
            int m = BEARD_LAT_REACH;
            return x >= baseBox.minX() - m && x <= baseBox.maxX() + m
                && z >= baseBox.minZ() - m && z <= baseBox.maxZ() + m;
        }
        // DT3_CAP + 1 outside the padded grid or without a field, and the carve falls back to the 2.5D ellipse
        int dt3At(int x, int y, int z) {
            if (dt3 == null) return DT3_CAP + 1;
            int i = x - dt3OX, j = z - dt3OZ;
            if (i < 0 || i >= dt3W || j < 0 || j >= dt3D) return DT3_CAP + 1;
            int L = y - dt3YLo;
            if (L < 0 || L >= dt3Layers) return DT3_CAP + 1;
            return dt3[(L * dt3D + j) * dt3W + i] & 0xFF;
        }
        boolean isFilled(int bit) { return filledOcc != null && (filledOcc[bit >> 6] & (1L << (bit & 63))) != 0; }
        boolean isCorridor(int bit) { return corridorOcc != null && (corridorOcc[bit >> 6] & (1L << (bit & 63))) != 0; }
        int colLo(int bit) { return gLo + (colLoOff[bit] & 0xFFFF); }
        int colHi(int bit) { return gLo + (colHiOff[bit] & 0xFFFF); }

        long[] groundFoot;
        long[] groundRaised;
        long[] groundPad;
        int groundFloorY = Integer.MIN_VALUE;
        private volatile CityGroundPlan groundPlan;
        private volatile boolean groundPlanDone;

        int soleAt(int x, int z) {
            if (groundFoot == null) return Integer.MIN_VALUE;
            int i = x - oX, j = z - oZ;
            if (i < 0 || i >= w || j < 0 || j >= d) return Integer.MIN_VALUE;
            int bit = i + j * w;
            if ((groundFoot[bit >> 6] & (1L << (bit & 63))) == 0) return Integer.MIN_VALUE;
            boolean up = groundRaised != null && (groundRaised[bit >> 6] & (1L << (bit & 63))) != 0;
            return groundFloor() + (up ? 1 : 0);
        }

        boolean padAt(int x, int z) {
            if (groundPad == null) return false;
            int i = x - oX, j = z - oZ;
            if (i < 0 || i >= w || j < 0 || j >= d) return false;
            int bit = i + j * w;
            return (groundPad[bit >> 6] & (1L << (bit & 63))) != 0;
        }

        int groundFloor() {
            return groundFoot != null && groundFloorY != Integer.MIN_VALUE ? groundFloorY : baseBox.minY();
        }

        @org.jetbrains.annotations.Nullable
        CityGroundPlan groundPlan() {
            if (!basePedestal || baseBox == null || floating) return null;
            if (groundPlanDone) return groundPlan;
            synchronized (this) {
                if (!groundPlanDone && groundFoot == null) {
                    groundPlanDone = true;
                    BeyondStructureCarver.the_beyond$logNoGroundFoot(this);
                }
                if (!groundPlanDone) {
                    ColumnScratch probe = new ColumnScratch();
                    int[] col = { Integer.MIN_VALUE, Integer.MIN_VALUE };
                    // The start's box, which every chunk carving the start intersects, is the mask less its pad.
                    int pad = BeyondStructureCarver.ENVELOPE_PAD;
                    BoundingBox reach = new BoundingBox(oX + pad, baseBox.minY(), oZ + pad,
                            oX + w - 1 - pad, baseBox.maxY(), oZ + d - 1 - pad);
                    CityGroundPlan p = CityGroundPlan.compute(baseBox, reach, groundFloor(),
                            this::soleAt, this::padAt,
                            (x, y, z) -> {
                                if (col[0] != x || col[1] != z) {
                                    initColumnScratch(x, z, (float) Math.sqrt((double) x * x + (double) z * z), probe);
                                    col[0] = x; col[1] = z;
                                }
                                return isSolidTerrainScratch(y, probe);
                            },
                            BeyondStructureCarver::the_beyond$padLobe, BeyondStructureCarver::the_beyond$liftWave);
                    groundPlan = p;
                    groundPlanDone = true;
                    BeyondStructureCarver.the_beyond$logGroundPlan(this, p);
                }
            }
            return groundPlan;
        }

        private volatile long[] courtyardBits;

        /** A column of the start box that walls close in from its edge, the only place a pedestal's deck still fills. */
        boolean courtyard(int x, int z) {
            long[] bits = courtyardBits;
            if (bits == null) {
                synchronized (this) {
                    if (courtyardBits == null) courtyardBits = computeCourtyard();
                    bits = courtyardBits;
                }
            }
            int i = x - oX, j = z - oZ;
            if (i < 0 || i >= w || j < 0 || j >= d) return false;
            int bit = i + j * w;
            return (bits[bit >> 6] & (1L << (bit & 63))) != 0;
        }

        private long[] computeCourtyard() {
            long[] out = new long[((w * d) + 63) >> 6];
            if (baseBox == null) return out;
            int top = groundFloor() + 3;
            int bx0 = baseBox.minX(), bz0 = baseBox.minZ(), bw = baseBox.getXSpan(), bd = baseBox.getZSpan();
            boolean[] open = new boolean[bw * bd], reached = new boolean[bw * bd];
            int[] stack = new int[bw * bd];
            int sp = 0;
            for (int bj = 0; bj < bd; bj++) {
                for (int bi = 0; bi < bw; bi++) {
                    int i = bx0 + bi - oX, j = bz0 + bj - oZ, c = bi + bj * bw;
                    int bit = i + j * w;
                    // An arch overhead does not close a yard, since only a column standing from under floor + 3 is a wall.
                    boolean wall = i >= 0 && i < w && j >= 0 && j < d && (occ[bit >> 6] & (1L << (bit & 63))) != 0
                            && !isFilled(bit) && (wallLo != null ? wallLo[bit] : colLo(bit)) < top;
                    open[c] = !wall;
                    if (open[c] && (bi == 0 || bj == 0 || bi == bw - 1 || bj == bd - 1)) { reached[c] = true; stack[sp++] = c; }
                }
            }
            while (sp > 0) {
                int c = stack[--sp], bi = c % bw, bj = c / bw;
                if (bi > 0 && open[c - 1] && !reached[c - 1]) { reached[c - 1] = true; stack[sp++] = c - 1; }
                if (bi < bw - 1 && open[c + 1] && !reached[c + 1]) { reached[c + 1] = true; stack[sp++] = c + 1; }
                if (bj > 0 && open[c - bw] && !reached[c - bw]) { reached[c - bw] = true; stack[sp++] = c - bw; }
                if (bj < bd - 1 && open[c + bw] && !reached[c + bw]) { reached[c + bw] = true; stack[sp++] = c + bw; }
            }
            for (int c = 0; c < bw * bd; c++) {
                if (!open[c] || reached[c]) continue;
                int i = bx0 + c % bw - oX, j = bz0 + c / bw - oZ;
                if (i < 0 || i >= w || j < 0 || j >= d) continue;
                int bit = i + j * w;
                out[bit >> 6] |= 1L << (bit & 63);
            }
            return out;
        }

        /** 0 is unknown, 1 open and 2 island rock right over the top, and threads that race here only write the same value. */
        private byte[] rockOverTopMemo;

        boolean rockOverTop(int x, int z, ColumnScratch probe) {
            int bit = (x - oX) + (z - oZ) * w;
            byte[] memo = rockOverTopMemo;
            if (memo == null) rockOverTopMemo = memo = new byte[w * d];
            byte v = memo[bit];
            if (v != 0) return v == 2;
            initColumnScratch(x, z, (float) Math.sqrt((double) x * x + (double) z * z), probe);
            boolean solid = isSolidTerrainScratch(colHi(bit) + 1, probe);
            memo[bit] = (byte) (solid ? 2 : 1);
            return solid;
        }
        // A 16-bit offset covers the full build height, so a tower more than 255 above gLo is not cut short and left uncarved.
        static void encodeColumnSpans(long[] occ, int[] cLo, int[] cHi, int gLo, short[] colLoOff, short[] colHiOff, int n) {
            for (int bit = 0; bit < n; bit++) {
                if ((occ[bit >> 6] & (1L << (bit & 63))) == 0) continue;
                int lo = cLo[bit] - gLo, hi = cHi[bit] - gLo;
                if (lo < 0) lo = 0;
                if (lo > 0xFFFF) lo = 0xFFFF;
                if (hi > 0xFFFF) hi = 0xFFFF;
                if (hi < lo) hi = lo;
                colLoOff[bit] = (short) lo;
                colHiOff[bit] = (short) hi;
            }
        }
        static byte[] buildDt3(int w, int d, int gLo, int gHi, int dt3W, int dt3D, int dt3YLo, int dt3Layers,
                               IntArrayList blockI, IntArrayList blockJ, IntArrayList blockY,
                               long[] occ, int[] cLo, int[] cHi, boolean[] hasBlock) {
            if (dt3W <= 0 || dt3D <= 0 || dt3Layers <= 0 || gHi < gLo) return null;
            byte[] occ3 = new byte[dt3W * dt3D * dt3Layers];
            java.util.Arrays.fill(occ3, (byte) DT3_CAP);
            boolean seeded = false;
            if (blockI != null) {
                for (int k = 0, m = blockI.size(); k < m; k++) {
                    int i = blockI.getInt(k) + DT3_CAP, j = blockJ.getInt(k) + DT3_CAP, L = blockY.getInt(k) - dt3YLo;
                    if (i < 0 || i >= dt3W || j < 0 || j >= dt3D || L < 0 || L >= dt3Layers) continue;
                    occ3[(L * dt3D + j) * dt3W + i] = 0;
                    seeded = true;
                }
            }
            // An occupied column with no captured block seeds its whole slab, to match the 2.5D model.
            int n = w * d;
            for (int bit = 0; bit < n; bit++) {
                if ((occ[bit >> 6] & (1L << (bit & 63))) == 0) continue;
                if (hasBlock != null && hasBlock[bit]) continue;
                int i = (bit % w) + DT3_CAP, j = (bit / w) + DT3_CAP;
                int yLo = cLo[bit], yHi = cHi[bit];
                if (yHi < yLo) continue;
                for (int y = yLo; y <= yHi; y++) {
                    int L = y - dt3YLo;
                    if (L < 0 || L >= dt3Layers) continue;
                    occ3[(L * dt3D + j) * dt3W + i] = 0;
                    seeded = true;
                }
            }
            if (!seeded) return null;
            chebyshevDT3(occ3, dt3W, dt3D, dt3Layers, DT3_CAP);
            return occ3;
        }
        private static boolean wallAtY(long[] occ, int[] cLo, int[] cHi, int bit, int y) {
            if ((occ[bit >> 6] & (1L << (bit & 63))) == 0) return false;
            return cLo[bit] <= y && y <= cHi[bit];
        }
        // borderSource=true treats out-of-grid as a distance-0 source, so the erosion step never seals the exterior.
        static void chebyshevDT(int[] dist, int w, int d, int cap, boolean borderSource) {
            for (int z = 0; z < d; z++) {
                for (int x = 0; x < w; x++) {
                    int c = x + z * w, best = dist[c];
                    if (best == 0) continue;
                    if (x > 0)              { int v = dist[c - 1] + 1;     if (v < best) best = v; }
                    if (z > 0)              { int v = dist[c - w] + 1;     if (v < best) best = v; }
                    if (z > 0 && x > 0)     { int v = dist[c - w - 1] + 1; if (v < best) best = v; }
                    if (z > 0 && x < w - 1) { int v = dist[c - w + 1] + 1; if (v < best) best = v; }
                    if (borderSource && (x == 0 || z == 0) && best > 1) best = 1;
                    if (best > cap) best = cap;
                    dist[c] = best;
                }
            }
            for (int z = d - 1; z >= 0; z--) {
                for (int x = w - 1; x >= 0; x--) {
                    int c = x + z * w, best = dist[c];
                    if (best == 0) continue;
                    if (x < w - 1)              { int v = dist[c + 1] + 1;     if (v < best) best = v; }
                    if (z < d - 1)              { int v = dist[c + w] + 1;     if (v < best) best = v; }
                    if (z < d - 1 && x < w - 1) { int v = dist[c + w + 1] + 1; if (v < best) best = v; }
                    if (z < d - 1 && x > 0)     { int v = dist[c + w - 1] + 1; if (v < best) best = v; }
                    if (borderSource && (x == w - 1 || z == d - 1) && best > 1) best = 1;
                    dist[c] = best;
                }
            }
        }
        // two-pass 3x3x3 distance transform with no border source, so outside the seeds it reads DT3_CAP, not 0
        static void chebyshevDT3(byte[] dist, int w, int d, int layers, int cap) {
            for (int L = 0; L < layers; L++) {
                for (int z = 0; z < d; z++) {
                    for (int x = 0; x < w; x++) {
                        int c = (L * d + z) * w + x, best = dist[c] & 0xFF;
                        if (best == 0) continue;
                        for (int dL = -1; dL <= 0; dL++) {
                            int lz = L + dL; if (lz < 0) continue;
                            int dzMax = (dL == 0) ? 0 : 1;
                            for (int dz = -1; dz <= dzMax; dz++) {
                                int zz = z + dz; if (zz < 0 || zz >= d) continue;
                                int dxMax = (dL == 0 && dz == 0) ? -1 : 1;
                                for (int dx = -1; dx <= dxMax; dx++) {
                                    int xx = x + dx; if (xx < 0 || xx >= w) continue;
                                    int v = (dist[(lz * d + zz) * w + xx] & 0xFF) + 1;
                                    if (v < best) best = v;
                                }
                            }
                        }
                        if (best > cap) best = cap;
                        dist[c] = (byte) best;
                    }
                }
            }
            for (int L = layers - 1; L >= 0; L--) {
                for (int z = d - 1; z >= 0; z--) {
                    for (int x = w - 1; x >= 0; x--) {
                        int c = (L * d + z) * w + x, best = dist[c] & 0xFF;
                        if (best == 0) continue;
                        for (int dL = 0; dL <= 1; dL++) {
                            int lz = L + dL; if (lz >= layers) continue;
                            int dzMin = (dL == 0) ? 0 : -1;
                            for (int dz = dzMin; dz <= 1; dz++) {
                                int zz = z + dz; if (zz < 0 || zz >= d) continue;
                                int dxMin = (dL == 0 && dz == 0) ? 1 : -1;
                                for (int dx = dxMin; dx <= 1; dx++) {
                                    int xx = x + dx; if (xx < 0 || xx >= w) continue;
                                    int v = (dist[(lz * d + zz) * w + xx] & 0xFF) + 1;
                                    if (v < best) best = v;
                                }
                            }
                        }
                        if (best > cap) best = cap;
                        dist[c] = (byte) best;
                    }
                }
            }
        }
        /** Clears enclosed interior void per Y so islands can't form inside, bays wider than closeR stay terrain. */
        static int fillEnclosed(long[] occ, long[] filledOcc, int w, int d, int[] cLo, int[] cHi, int gLo, int gHi, int closeR) {
            if (w <= 2 || d <= 2 || gHi < gLo) return 0;
            int n = w * d;
            int[] runLo = new int[n], runHi = new int[n], bestLo = new int[n], bestHi = new int[n];
            java.util.Arrays.fill(runLo, Integer.MAX_VALUE); java.util.Arrays.fill(runHi, Integer.MIN_VALUE);
            java.util.Arrays.fill(bestLo, Integer.MAX_VALUE); java.util.Arrays.fill(bestHi, Integer.MIN_VALUE);
            int cap = closeR + 1;
            int[] dist = new int[n];
            boolean[] wall = new boolean[n];
            boolean[] inC = new boolean[n];
            boolean[] reached = new boolean[n];
            int[] stack = new int[n];
            for (int y = gLo; y <= gHi; y++) {
                for (int c = 0; c < n; c++) { wall[c] = wallAtY(occ, cLo, cHi, c, y); dist[c] = wall[c] ? 0 : cap; }
                chebyshevDT(dist, w, d, cap, false);
                // erode to the closing, then put the raw walls back, or the open border erodes real walls and the flood leaks
                for (int c = 0; c < n; c++) dist[c] = (dist[c] > closeR) ? 0 : cap;
                chebyshevDT(dist, w, d, cap, true);
                for (int c = 0; c < n; c++) inC[c] = dist[c] > closeR || wall[c];
                java.util.Arrays.fill(reached, false);
                int sp = 0;
                for (int x = 0; x < w; x++) {
                    int top = x, bot = x + (d - 1) * w;
                    if (!inC[top] && !reached[top]) { reached[top] = true; stack[sp++] = top; }
                    if (!inC[bot] && !reached[bot]) { reached[bot] = true; stack[sp++] = bot; }
                }
                for (int z = 0; z < d; z++) {
                    int left = z * w, right = (w - 1) + z * w;
                    if (!inC[left] && !reached[left]) { reached[left] = true; stack[sp++] = left; }
                    if (!inC[right] && !reached[right]) { reached[right] = true; stack[sp++] = right; }
                }
                while (sp > 0) {
                    int bit = stack[--sp];
                    int x = bit % w, z = bit / w;
                    if (x > 0)     { int nb = bit - 1; if (!reached[nb] && !inC[nb]) { reached[nb] = true; stack[sp++] = nb; } }
                    if (x < w - 1) { int nb = bit + 1; if (!reached[nb] && !inC[nb]) { reached[nb] = true; stack[sp++] = nb; } }
                    if (z > 0)     { int nb = bit - w; if (!reached[nb] && !inC[nb]) { reached[nb] = true; stack[sp++] = nb; } }
                    if (z < d - 1) { int nb = bit + w; if (!reached[nb] && !inC[nb]) { reached[nb] = true; stack[sp++] = nb; } }
                }
                // an empty column clears here only if the flood cannot reach it, since a reached one drains out and stays terrain
                for (int bit = 0; bit < n; bit++) {
                    if ((occ[bit >> 6] & (1L << (bit & 63))) != 0) continue;
                    if (reached[bit]) continue;
                    if (runHi[bit] == y - 1) { runHi[bit] = y; continue; }
                    if (runHi[bit] >= runLo[bit] && (bestHi[bit] < bestLo[bit]
                            || runHi[bit] - runLo[bit] > bestHi[bit] - bestLo[bit])) {
                        bestLo[bit] = runLo[bit]; bestHi[bit] = runHi[bit];
                    }
                    runLo[bit] = y; runHi[bit] = y;
                }
            }
            int filled = 0;
            for (int bit = 0; bit < n; bit++) {
                if (runHi[bit] >= runLo[bit] && (bestHi[bit] < bestLo[bit]
                        || runHi[bit] - runLo[bit] > bestHi[bit] - bestLo[bit])) {
                    bestLo[bit] = runLo[bit]; bestHi[bit] = runHi[bit];
                }
                if (bestHi[bit] < bestLo[bit]) continue;
                occ[bit >> 6] |= (1L << (bit & 63));
                filledOcc[bit >> 6] |= (1L << (bit & 63));
                cLo[bit] = bestLo[bit]; cHi[bit] = bestHi[bit];
                filled++;
            }
            return filled;
        }
        boolean occupied(int x, int z) {
            int i = x - oX, j = z - oZ;
            if (i < 0 || i >= w || j < 0 || j >= d) return false;
            int bit = i + j * w;
            return (occ[bit >> 6] & (1L << (bit & 63))) != 0;
        }
        int nearestOccupiedDist(int x, int z, int reach) {
            if (occupied(x, z)) return 0;
            int best = reach + 1;
            for (int dz = -reach; dz <= reach; dz++) {
                for (int dx = -reach; dx <= reach; dx++) {
                    int c = Math.max(Math.abs(dx), Math.abs(dz));
                    if (c >= best) continue;
                    if (occupied(x + dx, z + dz)) best = c;
                }
            }
            return best;
        }
        /** The column a fringe cell erodes toward, so the cut follows the local lobe height, -1 if none. */
        int nearestOccupiedBit(int x, int z, int reach) {
            if (x < oX - reach || x > oX + w - 1 + reach || z < oZ - reach || z > oZ + d - 1 + reach) return -1;
            int i = x - oX, j = z - oZ;
            if (i >= 0 && i < w && j >= 0 && j < d) {
                int bit = i + j * w;
                if ((occ[bit >> 6] & (1L << (bit & 63))) != 0) return bit;
            }
            int best = reach + 1, bestBit = -1;
            for (int dz = -reach; dz <= reach; dz++) {
                for (int dx = -reach; dx <= reach; dx++) {
                    int c = Math.max(Math.abs(dx), Math.abs(dz));
                    if (c >= best) continue;
                    if (occupied(x + dx, z + dz)) { best = c; bestBit = (x + dx - oX) + (z + dz - oZ) * w; }
                }
            }
            return bestBit;
        }
        // rings of growing r meet the nearest box first, so the d == 0 break and the lateral prune fire early
        int collectOccupiedBits(int x, int z, int reach,
                                int[] oDxz, int[] oLo, int[] oHi, int[] oGLo, boolean[] oSeat, boolean[] oFilled, boolean[] oDist,
                                boolean[] oBase, CarveMask[] oMask, int[] oColX, int[] oColZ, int[] oD2, int n) {
            return collectOccupiedBits(x, z, reach, oDxz, oLo, oHi, oGLo, oSeat, oFilled, oDist, oBase, oMask, oColX, oColZ, oD2, null, n);
        }
        int collectOccupiedBits(int x, int z, int reach,
                                int[] oDxz, int[] oLo, int[] oHi, int[] oGLo, boolean[] oSeat, boolean[] oFilled, boolean[] oDist,
                                boolean[] oBase, CarveMask[] oMask, int[] oColX, int[] oColZ, int[] oD2, boolean[] oCorr, int n) {
            if (x < oX - reach || x > oX + w - 1 + reach || z < oZ - reach || z > oZ + d - 1 + reach) return n;
            for (int r = 0; r <= reach; r++) {
                for (int dz = -r; dz <= r; dz++) {
                    boolean fullRow = (dz == -r || dz == r);
                    int step = fullRow ? 1 : Math.max(1, 2 * r);
                    for (int dx = -r; dx <= r; dx += step) {
                        int xx = x + dx - oX, zz = z + dz - oZ;
                        if (xx < 0 || xx >= w || zz < 0 || zz >= d) continue;
                        int bit = xx + zz * w;
                        if ((occ[bit >> 6] & (1L << (bit & 63))) == 0) continue;
                        oDxz[n] = r;
                        oD2[n] = dx * dx + dz * dz;
                        oLo[n] = colLo(bit); oHi[n] = colHi(bit); oGLo[n] = gLo; oSeat[n] = seated; oFilled[n] = isFilled(bit); oDist[n] = distributed;
                        oBase[n] = distributed && inBaseFootprint(x + dx, z + dz);
                        oMask[n] = this;
                        oColX[n] = x + dx; oColZ[n] = z + dz;
                        if (oCorr != null) oCorr[n] = isCorridor(bit);
                        n++;
                    }
                }
            }
            return n;
        }
        public static CarveMask fromBlocks(int[][] entries, int[][] solid, BoundingBox baseBox,
                                           boolean seated, int closeR, boolean distributed, boolean layerDistributed) {
            int oX = Integer.MAX_VALUE, oZ = Integer.MAX_VALUE, mX = Integer.MIN_VALUE, mZ = Integer.MIN_VALUE;
            int gLo = Integer.MAX_VALUE, gHi = Integer.MIN_VALUE;
            for (int[] e : entries) {
                oX = Math.min(oX, e[0]); oZ = Math.min(oZ, e[2]);
                mX = Math.max(mX, e[0]); mZ = Math.max(mZ, e[2]);
                gLo = Math.min(gLo, e[1]); gHi = Math.max(gHi, e[1]);
            }
            final int envPad = BeyondStructureCarver.ENVELOPE_PAD;
            int w = mX - oX + 1 + 2 * envPad, d = mZ - oZ + 1 + 2 * envPad;
            oX -= envPad; oZ -= envPad;
            long[] occ = new long[((w * d) + 63) >> 6];
            int[] cLo = new int[w * d], cHi = new int[w * d];
            java.util.Arrays.fill(cLo, Integer.MAX_VALUE);
            java.util.Arrays.fill(cHi, Integer.MIN_VALUE);
            for (int[] e : entries) {
                int bit = (e[0] - oX) + (e[2] - oZ) * w;
                occ[bit >> 6] |= (1L << (bit & 63));
                if (e[1] < cLo[bit]) cLo[bit] = e[1];
                if (e[1] > cHi[bit]) cHi[bit] = e[1];
            }
            IntArrayList bI = null, bJ = null, bY = null;
            boolean[] hasBlock = null;
            if (distributed) {
                bI = new IntArrayList(); bJ = new IntArrayList(); bY = new IntArrayList();
                hasBlock = new boolean[w * d];
                for (int[] q : solid) {
                    int i = q[0] - oX, j = q[2] - oZ;
                    if (i < 0 || i >= w || j < 0 || j >= d) continue;
                    hasBlock[i + j * w] = true;
                    bI.add(i); bJ.add(j); bY.add(q[1]);
                }
            }
            long[] filledOcc = new long[((w * d) + 63) >> 6];
            int filled = fillEnclosed(occ, filledOcc, w, d, cLo, cHi, gLo, gHi, closeR);
            short[] colLoOff = new short[w * d], colHiOff = new short[w * d];
            encodeColumnSpans(occ, cLo, cHi, gLo, colLoOff, colHiOff, w * d);
            byte[] dt3 = null; int dt3OX = 0, dt3OZ = 0, dt3W = 0, dt3D = 0, dt3YLo = 0, dt3Layers = 0;
            if (distributed) {
                dt3OX = oX - DT3_CAP; dt3OZ = oZ - DT3_CAP; dt3W = w + 2 * DT3_CAP; dt3D = d + 2 * DT3_CAP;
                dt3YLo = gLo - DT3_CAP; dt3Layers = (gHi - gLo) + 1 + 2 * DT3_CAP;
                dt3 = buildDt3(w, d, gLo, gHi, dt3W, dt3D, dt3YLo, dt3Layers, bI, bJ, bY, occ, cLo, cHi, hasBlock);
                if (dt3 == null) { dt3OX = 0; dt3OZ = 0; dt3W = 0; dt3D = 0; dt3YLo = 0; dt3Layers = 0; }
            }
            return new CarveMask(oX, oZ, w, d, occ, colLoOff, colHiOff, filledOcc, gLo, gHi, seated, distributed,
                    layerDistributed, FOUNDATION_DEPTH, filled, dt3, dt3OX, dt3OZ, dt3W, dt3D, dt3YLo, dt3Layers,
                    baseBox);
        }

        public static CarveMask fromBoxes(List<BoundingBox> boxes, boolean seated) {
            return fromBoxes(boxes, seated, 0);
        }
        public static CarveMask fromBoxes(List<BoundingBox> boxes, boolean seated, int closeR) {
            return fromBoxes(boxes, seated, closeR, false);
        }
        public static CarveMask fromBoxes(List<BoundingBox> boxes, boolean seated, int closeR, boolean distributed) {
            return fromBoxes(boxes, seated, closeR, distributed, distributed);
        }
        public static CarveMask fromBoxes(List<BoundingBox> boxes, boolean seated, int closeR, boolean distributed, boolean layerDistributed) {
            return fromBoxes(boxes, seated, closeR, distributed, layerDistributed, false);
        }
        /** {@code connectDetached} runs the real connector in buildMask's order, so its columns reach colLo/colHi and dt3. */
        public static CarveMask fromBoxes(List<BoundingBox> boxes, boolean seated, int closeR, boolean distributed, boolean layerDistributed, boolean connectDetached) {
            int oX = Integer.MAX_VALUE, oZ = Integer.MAX_VALUE, mX = Integer.MIN_VALUE, mZ = Integer.MIN_VALUE;
            int gLo = Integer.MAX_VALUE, gHi = Integer.MIN_VALUE;
            for (BoundingBox b : boxes) {
                oX = Math.min(oX, b.minX()); oZ = Math.min(oZ, b.minZ());
                mX = Math.max(mX, b.maxX()); mZ = Math.max(mZ, b.maxZ());
                gLo = Math.min(gLo, b.minY()); gHi = Math.max(gHi, b.maxY());
            }
            final int envPad = BeyondStructureCarver.ENVELOPE_PAD;
            int w = mX - oX + 1 + 2 * envPad, d = mZ - oZ + 1 + 2 * envPad;
            oX -= envPad; oZ -= envPad;
            long[] occ = new long[((w * d) + 63) >> 6];
            int[] cLo = new int[w * d], cHi = new int[w * d];
            java.util.Arrays.fill(cLo, Integer.MAX_VALUE);
            java.util.Arrays.fill(cHi, Integer.MIN_VALUE);
            for (BoundingBox b : boxes) {
                for (int wz = b.minZ(); wz <= b.maxZ(); wz++) {
                    for (int wx = b.minX(); wx <= b.maxX(); wx++) {
                        int bit = (wx - oX) + (wz - oZ) * w;
                        occ[bit >> 6] |= (1L << (bit & 63));
                        if (b.minY() < cLo[bit]) cLo[bit] = b.minY();
                        if (b.maxY() > cHi[bit]) cHi[bit] = b.maxY();
                    }
                }
            }
            long[] corrOcc = null;
            if (connectDetached) {
                int[] gy = { gLo, gHi };
                corrOcc = new long[((w * d) + 63) >> 6];
                BeyondStructureCarver.the_beyond$connectDetached(boxes, occ, cLo, cHi, w, d, gy, oX, oZ, corrOcc);
                gLo = gy[0]; gHi = gy[1];
            }
            // Real-block seeds, so a lateral air gap between boxes stays far in true 3D instead of bridged by a column.
            IntArrayList bI = null, bJ = null, bY = null; boolean[] hasBlock = null;
            if (distributed) {
                bI = new IntArrayList(); bJ = new IntArrayList(); bY = new IntArrayList();
                hasBlock = new boolean[w * d];
                for (BoundingBox b : boxes) {
                    for (int wz = b.minZ(); wz <= b.maxZ(); wz++) {
                        for (int wx = b.minX(); wx <= b.maxX(); wx++) {
                            int i = wx - oX, j = wz - oZ;
                            hasBlock[i + j * w] = true;
                            for (int wy = b.minY(); wy <= b.maxY(); wy++) { bI.add(i); bJ.add(j); bY.add(wy); }
                        }
                    }
                }
            }
            long[] filledOcc = new long[((w * d) + 63) >> 6];
            int filled = fillEnclosed(occ, filledOcc, w, d, cLo, cHi, gLo, gHi, closeR);
            short[] colLoOff = new short[w * d], colHiOff = new short[w * d];
            encodeColumnSpans(occ, cLo, cHi, gLo, colLoOff, colHiOff, w * d);
            byte[] dt3 = null; int dt3OX = 0, dt3OZ = 0, dt3W = 0, dt3D = 0, dt3YLo = 0, dt3Layers = 0;
            if (distributed) {
                dt3OX = oX - DT3_CAP; dt3OZ = oZ - DT3_CAP; dt3W = w + 2 * DT3_CAP; dt3D = d + 2 * DT3_CAP;
                dt3YLo = gLo - DT3_CAP; dt3Layers = (gHi - gLo) + 1 + 2 * DT3_CAP;
                dt3 = buildDt3(w, d, gLo, gHi, dt3W, dt3D, dt3YLo, dt3Layers, bI, bJ, bY, occ, cLo, cHi, hasBlock);
                if (dt3 == null) { dt3OX = 0; dt3OZ = 0; dt3W = 0; dt3D = 0; dt3YLo = 0; dt3Layers = 0; }
            }
            CarveMask built = new CarveMask(oX, oZ, w, d, occ, colLoOff, colHiOff, filledOcc, gLo, gHi, seated, distributed, layerDistributed, FOUNDATION_DEPTH, filled,
                    dt3, dt3OX, dt3OZ, dt3W, dt3D, dt3YLo, dt3Layers, boxes.isEmpty() ? null : boxes.get(0));
            built.corridorOcc = corrOcc;
            return built;
        }
    }

    private final BeyondStructureCarver the_beyond$carver = new BeyondStructureCarver(this);

    public List<CarveMask> the_beyond$collectCarveMasks(StructureManager sm, ChunkPos cp) {
        return the_beyond$carver.the_beyond$collectCarveMasks(sm, cp);
    }

    public java.util.Collection<net.minecraft.world.level.levelgen.structure.StructureStart> the_beyond$knownStarts() {
        return the_beyond$carver.the_beyond$knownStarts();
    }

    public BeyondStructureCarver.TerrainSnapshot the_beyond$snapshotCarveTerrain(ChunkAccess chunk, List<CarveMask> masks) {
        return the_beyond$carver.the_beyond$snapshotCarveTerrain(chunk, masks);
    }

    public int the_beyond$dropCarveDebris(WorldGenLevel level, ChunkAccess chunk, List<CarveMask> masks,
            BeyondStructureCarver.TerrainSnapshot snap) {
        return the_beyond$carver.the_beyond$dropCarveDebris(level, chunk, masks, snap);
    }
    public void the_beyond$placeUnreferencedCarveStructures(net.minecraft.world.level.WorldGenLevel level,
            StructureManager sm, ChunkAccess chunk) {
        the_beyond$carver.the_beyond$placeUnreferencedCarveStructures(level, sm, chunk);
    }
    public boolean the_beyond$landmarkInForeignCavity(StructureManager sm, StructureStart self, ChunkPos decorChunk) {
        return the_beyond$carver.the_beyond$landmarkInForeignCavity(sm, self, decorChunk);
    }

    public static final int STRUCT_FEATURE_MARGIN_DOWN = 6, STRUCT_FEATURE_MARGIN_UP = 2, STRUCT_FEATURE_MARGIN_LAT = 4;
    public static final int LAKE_PIECE_SHORE = 2;
    public static boolean the_beyond$insideAnyPieceBox(List<CarveMask> masks, int x, int y, int z) {
        for (int i = 0, n = masks.size(); i < n; i++) {
            if (masks.get(i).insideBoxAt(x, y, z)) return true;
        }
        return false;
    }

    /** Inside a piece box or the ground under it, widened by the lake shore with rounded corners. */
    public static boolean the_beyond$insideAnyPieceClearance(List<CarveMask> masks, int x, int y, int z) {
        for (int i = 0, n = masks.size(); i < n; i++) {
            BoundingBox[] boxes = masks.get(i).pieceBoxes;
            if (boxes == null) continue;
            for (BoundingBox b : boxes) {
                if (y < b.minY() - STRUCT_FEATURE_MARGIN_DOWN || y > b.maxY() + STRUCT_FEATURE_MARGIN_UP) continue;
                int dx = Math.max(0, Math.max(b.minX() - x, x - b.maxX()));
                int dz = Math.max(0, Math.max(b.minZ() - z, z - b.maxZ()));
                if (dx * dx + dz * dz <= LAKE_PIECE_SHORE * LAKE_PIECE_SHORE + 1) return true;
            }
        }
        return false;
    }

    /** The whole box counts and not only its blocks, since the gellid void's pool lies in the open middle of the structure. */
    public static boolean the_beyond$insideAnyStructureFootprint(List<CarveMask> masks, int x, int y, int z) {
        for (int i = 0, n = masks.size(); i < n; i++) {
            CarveMask m = masks.get(i);
            if (x < m.oX - STRUCT_FEATURE_MARGIN_LAT || x >= m.oX + m.w + STRUCT_FEATURE_MARGIN_LAT
                    || z < m.oZ - STRUCT_FEATURE_MARGIN_LAT || z >= m.oZ + m.d + STRUCT_FEATURE_MARGIN_LAT) continue;
            if (y >= m.gLo - STRUCT_FEATURE_MARGIN_DOWN && y <= m.gHi + STRUCT_FEATURE_MARGIN_UP) return true;
        }
        return false;
    }

    private static final class BeardCtx implements DensityFunction.FunctionContext {
        int x, y, z;
        @Override public int blockX() { return x; }
        @Override public int blockY() { return y; }
        @Override public int blockZ() { return z; }
    }

    private static double cyclicDensity(int y, double cycleHeight) {
        // Written like floorMod, since Java's % keeps the dividend's sign, which would invert the modifier below y=0.
        double mod = ((y % cycleHeight) + cycleHeight) % cycleHeight;
        double normalizedY = mod / cycleHeight;
        if (normalizedY < 0.8) {
            return Math.sin((normalizedY / 0.8) * (Math.PI / 2));
        } else {
            return 1 - (normalizedY - 0.8) / 0.2;
        }
    }

    public static int islandBandBottom(int dimMinY) { return dimMinY + 64 - TERRAIN_Y_OFFSET + 1; }
    public static int islandBandTop(int dimMaxY) { return dimMaxY - TERRAIN_Y_OFFSET - 1; }

    static double edgeGradientFactor(double y, int dimMinY, int dimMaxY) {
        final double bottomZeroY = dimMinY + 64;
        final double bottomFadeEnd = bottomZeroY + 64;
        final double topZeroY = dimMaxY;
        final double topFadeStart = topZeroY - 64;
        double gradientBottom = 1.0;
        double gradientTop = 1.0;

        if (y <= bottomFadeEnd) {
            gradientBottom = (y - bottomZeroY) / 64.0;
            if (y < bottomZeroY) {
                gradientBottom = 0.0;
            }
        }

        if (y >= topFadeStart) {
            // Clamped, since y above topZeroY would flip the sign and leak phantom solid biomes at high y.
            gradientTop = Math.max(0.0, (topZeroY - y) / 64.0);
        }

        return gradientBottom * gradientTop;
    }

    private static double edgeGradient(double y, double noiseValue, int dimMinY, int dimMaxY) {
        return edgeGradientFactor(y, dimMinY, dimMaxY) * noiseValue;
    }

    private static double globalNoiseOffset(double min, double max, double x, double z, PerlinSimplexNoise noise) {
        double noiseValue = noise.getValue(x, z, false);
        return min + (max - min) * ((noiseValue + 1) / 2);
    }

    private static double globalNoiseOffsetMultirotation(double min, double max, double x, double z, PerlinSimplexNoise noise) {
        double r0 = noise.getValue( x,  z, false);
        double r1 = noise.getValue(-z,  x, false);
        double r2 = noise.getValue(-x, -z, false);
        double r3 = noise.getValue( z, -x, false);
        double avg = (r0 + r1 + r2 + r3) * 0.25;
        return min + (max - min) * ((avg + 1) * 0.5);
    }

    private static double globalNoiseOffsetBlur3x3(double min, double max, double x, double z, PerlinSimplexNoise noise) {
        final double delta = 1.0; // one simplex cell in noise-space
        double sum = 0.0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                sum += noise.getValue(x + dx * delta, z + dz * delta, false);
            }
        }
        double avg = sum / 9.0;
        return min + (max - min) * ((avg + 1) * 0.5);
    }

    private static double globalNoiseOffsetDistanceAdaptive(
            double min, double max, double refRadius,
            int worldX, int worldZ, PerlinSimplexNoise noise) {
        double r = Math.sqrt((double) worldX * worldX + (double) worldZ * worldZ);
        double atten = (r <= refRadius) ? 1.0 : (refRadius / r);
        double mid = (min + max) * 0.5;
        double halfRange = (max - min) * 0.5;
        double nx = worldX * 0.000001;
        double nz = worldZ * 0.000001;
        double noiseValue = noise.getValue(nx, nz, false);
        return mid + halfRange * atten * noiseValue;
    }

    private static double globalNoiseOffsetLocalWrap(
            double min, double max, int wrapRange,
            int worldX, int worldZ, PerlinSimplexNoise noise) {
        int hx = pingPongWrap(worldX, 0, wrapRange);
        int hz = pingPongWrap(worldZ, 0, wrapRange);
        double nx = hx * 0.000001;
        double nz = hz * 0.000001;
        double noiseValue = noise.getValue(nx, nz, false);
        return min + (max - min) * ((noiseValue + 1) * 0.5);
    }

    public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
        DecimalFormat decimalformat = new DecimalFormat("0.000");
        int globalX = pos.getX();
        int globalZ = pos.getZ();

        computeNoisesIfNotPresent(random);

        float distanceFromOrigin = (float) Math.sqrt((double) globalX * globalX + (double) globalZ * globalZ);
        long packed = computeWrappedCoords(globalX, globalZ);
        int wrappedX = unpackWrappedX(packed);
        int wrappedZ = unpackWrappedZ(packed);
        double horizontalBaseScale = getHorizontalBaseScale(wrappedX, wrappedZ);
        double verticalBaseScale = getVerticalBaseScale(wrappedX, wrappedZ);
        double threshold = getThreshold(wrappedX, wrappedZ, distanceFromOrigin);
        double cycleHeight = getCycleHeight(wrappedX, wrappedZ);
        double terrainNoise = getTerrainDensity(pos.getX(), pos.getY(), pos.getZ());
        double simplex = simplexNoise.getValue(pos.getX(), pos.getY(), pos.getZ());


        info.add("TerrainNoise T: " + decimalformat.format(terrainNoise) +
                " HS: " + decimalformat.format(horizontalBaseScale) +
                " VS: " + decimalformat.format(verticalBaseScale) +
                " Threshold: " + decimalformat.format(threshold) +
                " CH: " + decimalformat.format(cycleHeight));
    }

    @Override
    public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> structureSetLookup, RandomState randomState, long seed) {
        computeNoisesIfNotPresent(randomState);
        return super.createState(structureSetLookup, randomState, seed);
    }

    @Override
    public void applyCarvers(WorldGenRegion level, long seed, RandomState random, BiomeManager biomeManager, StructureManager structureManager, ChunkAccess chunk, GenerationStep.Carving step) {
        BeyondTerrainStateInternal.setDimBounds(level.getMinBuildHeight(), level.getMaxBuildHeight());
        super.applyCarvers(level, seed, random, biomeManager, structureManager, chunk, step);
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor height, RandomState random) {
        computeNoisesIfNotPresent(random);
        BeyondTerrainStateInternal.setDimBounds(height.getMinBuildHeight(), height.getMaxBuildHeight());
        // far-field terrain is Beyond's own density, so column readers use it too or they see phantom vanilla terrain
        double dist = Math.sqrt((double) x * x + (double) z * z);
        if (dist >= 650.0 && BeyondTerrainState.isActive()) {
            int minY = height.getMinBuildHeight();
            int columnHeight = height.getHeight();
            net.minecraft.world.level.block.state.BlockState[] states =
                    new net.minecraft.world.level.block.state.BlockState[columnHeight];
            net.minecraft.world.level.block.state.BlockState endStone = Blocks.END_STONE.defaultBlockState();
            net.minecraft.world.level.block.state.BlockState air = Blocks.AIR.defaultBlockState();
            ColumnScratch s = SCRATCH.get();
            initColumnScratch(x, z, (float) dist, s);
            for (int i = 0; i < columnHeight; i++) {
                states[i] = isSolidTerrainScratch(minY + i, s) ? endStone : air;
            }
            return new NoiseColumn(minY, states);
        }
        return super.getBaseColumn(x, z, height, random);
    }

    /** Flags the rock fillFromNoise leaves in a column that no structure touches, from the bottom of the world up. */
    public void naturalRock(int x, int z, LevelHeightAccessor height, RandomState random, boolean[] rock) {
        computeNoisesIfNotPresent(random);
        int minY = height.getMinBuildHeight();
        BeyondTerrainStateInternal.setDimBounds(minY, height.getMaxBuildHeight());
        Arrays.fill(rock, false);
        float dist = (float) Math.sqrt((double) x * x + (double) z * z);
        if (dist <= islandRadius + 50) {
            for (int y = 0; y <= 40; y++) {
                int i = y + 20 - minY;
                if (i >= 0 && i < rock.length) rock[i] = isMainIslandRock(x, y, z, islandRadius + 50);
            }
        } else if (dist >= 650) {
            ColumnScratch s = SCRATCH.get();
            initColumnScratch(x, z, dist, s);
            for (int i = 33; i < rock.length - 32; i++) {
                rock[i] = the_beyond$placesStoneAt(minY + i, s, s.cycleHeight, s.threshold, 0.0, y -> 0.0, null);
            }
        }
    }

    @Override
    public void buildSurface(WorldGenRegion level, StructureManager structureManager, RandomState random, ChunkAccess chunk) {
        if (OrganicExperiment.ON && getBiomeSource() instanceof BeyondEndBiomeSource source) {
            OrganicGrowth.prefetch(level, chunk, source, this);
        }
        computeNoisesIfNotPresent(random);
        BeyondTerrainStateInternal.setDimBounds(level.getMinBuildHeight(), level.getMaxBuildHeight());
        super.buildSurface(level, structureManager, random, chunk);
        try { the_beyond$skinStructureCover(structureManager, chunk); }
        catch (Throwable t) {
            if (BeyondGenDiagnostics.loggedMaskKeys.add("cover-skin-fail")) {
                com.thebeyond.TheBeyond.LOGGER.warn("[Beyond] cover re-skin skipped: {}", t.toString());
            }
        }
    }


    private static final int COVER_SKIN_DEPTH = 2;
    private static final int COVER_SKIN_LOOK = 12;
    private static final int COVER_SKIN_MARGIN = BeyondStructureCarver.ENVELOPE_LAT;

    private static int the_beyond$coverTop(ChunkAccess chunk, BlockPos.MutableBlockPos m, int x, int z, int top, int bottom) {
        for (int y = top; y > bottom; y--) {
            if (!chunk.getBlockState(m.set(x, y, z)).isAir()) return y;
        }
        return Integer.MIN_VALUE;
    }

    private static BlockState[] the_beyond$neighbourSkin(ChunkAccess chunk, BlockPos.MutableBlockPos m,
            int lx, int lz, ChunkPos cp, int top, int bottom) {
        for (int r = 1; r <= COVER_SKIN_LOOK; r++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dx = -r; dx <= r; dx++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int nx = lx + dx, nz = lz + dz;
                    if (nx < 0 || nx > 15 || nz < 0 || nz > 15) continue;
                    int wx = cp.getMinBlockX() + nx, wz = cp.getMinBlockZ() + nz;
                    int ny = the_beyond$coverTop(chunk, m, wx, wz, top, bottom);
                    if (ny == Integer.MIN_VALUE) continue;
                    BlockState st = chunk.getBlockState(m.set(wx, ny, wz));
                    if (st.is(Blocks.END_STONE) || st.isAir()) continue;
                    if (!st.isSolidRender(chunk, m)) continue;
                    BlockState[] col = new BlockState[COVER_SKIN_DEPTH];
                    for (int k = 0; k < COVER_SKIN_DEPTH; k++) {
                        int sy = ny - k;
                        col[k] = sy > bottom ? chunk.getBlockState(m.set(wx, sy, wz)) : null;
                    }
                    return col;
                }
            }
        }
        return null;
    }

    /** Re-skins a beard lift near a structure with a neighbour's surface, since the default block reads as a pale slab. */
    private void the_beyond$skinStructureCover(StructureManager structureManager, ChunkAccess chunk) {
        if (!BeyondTerrainState.isActive()) return;
        ChunkPos cp = chunk.getPos();
        List<CarveMask> masks = the_beyond$collectCarveMasks(structureManager, cp);
        if (masks.isEmpty()) return;
        BlockState def = Blocks.END_STONE.defaultBlockState();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int top = chunk.getMaxBuildHeight() - 1, bottom = chunk.getMinBuildHeight();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = cp.getMinBlockX() + lx, z = cp.getMinBlockZ() + lz;
                boolean near = false;
                for (int i = 0; i < masks.size() && !near; i++) {
                    CarveMask mk = masks.get(i);
                    for (int dz = -COVER_SKIN_MARGIN; dz <= COVER_SKIN_MARGIN && !near; dz++) {
                        for (int dx = -COVER_SKIN_MARGIN; dx <= COVER_SKIN_MARGIN && !near; dx++) {
                            near = mk.hasBoxAt(x + dx, z + dz);
                        }
                    }
                }
                if (!near) continue;
                int y = the_beyond$coverTop(chunk, m, x, z, top, bottom);
                if (y == Integer.MIN_VALUE || !chunk.getBlockState(m.set(x, y, z)).is(Blocks.END_STONE)) continue;
                BlockState[] skin = the_beyond$neighbourSkin(chunk, m, lx, lz, cp, top, bottom);
                if (skin == null) continue;
                // Course for course, since repeating the top block at every depth would double the biome's surface.
                for (int i = 0; i < COVER_SKIN_DEPTH; i++) {
                    BlockState st = skin[i];
                    if (st == null || st.isAir()) break;
                    if (!chunk.getBlockState(m.set(x, y - i, z)).is(Blocks.END_STONE)) break;
                    chunk.setBlockState(m.set(x, y - i, z), st, false);
                }
            }
        }
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        BeyondTerrainStateInternal.setDimBounds(level.getMinBuildHeight(), level.getMaxBuildHeight());
        super.applyBiomeDecoration(level, chunk, structureManager);
        if (OrganicExperiment.ON && getBiomeSource() instanceof BeyondEndBiomeSource source) {
            OrganicPainter.paintChunk(level, chunk, source, this, structureManager);
        }

        // Clear column (0,0) so its heightmap re-primes on Beyond's stone, or the exit portal spawns on a foreign top.
        if (BeyondTerrainState.isActive()) {
            ChunkPos cp = chunk.getPos();
            if (cp.x == 0 && cp.z == 0) {
                BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
                int top = chunk.getMaxBuildHeight() - 1;
                int floor = 60;
                net.minecraft.world.level.block.state.BlockState air = Blocks.AIR.defaultBlockState();
                for (int y = top; y >= floor; y--) {
                    mpos.set(0, y, 0);
                    if (!chunk.getBlockState(mpos).isAir()) {
                        chunk.setBlockState(mpos, air, false);
                    }
                }
            }
        }
    }

}
