package com.thebeyond.common.worldgen.features;

import com.mojang.serialization.Codec;
import com.thebeyond.TheBeyond;
import com.thebeyond.common.registry.BeyondBlocks;
import com.thebeyond.common.worldgen.AuroraciteFloor;
import com.thebeyond.compat.dt.DimensionalTearsCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

/** Dimensional Tears variant: auroracite above DT's fluid in the noise gaps, air when DT is absent. */
public class AuroraciteLayerDTFeature extends Feature<NoneFeatureConfiguration> {

    private static final ResourceLocation DT_FLUID_ID = ResourceLocation.parse("dimensional_tears:dimensional_tears");

    private static volatile BlockState cachedDTFluid;

    // Diagnostic: logs the first minY seen per world load to record which dim_type won.
    private static volatile int loggedMinY = Integer.MIN_VALUE;

    public AuroraciteLayerDTFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    public static void reset() {
        cachedDTFluid = null;
        loggedMinY = Integer.MIN_VALUE;
    }

    private static BlockState getDTFluidState() {
        BlockState cached = cachedDTFluid;
        if (cached != null) {
            return cached;
        }
        synchronized (AuroraciteLayerDTFeature.class) {
            if (cachedDTFluid == null) {
                Block block = BuiltInRegistries.BLOCK.get(DT_FLUID_ID);
                if (block == null || block == Blocks.AIR) {
                    cachedDTFluid = Blocks.AIR.defaultBlockState();
                } else {
                    BlockState state = block.defaultBlockState();
                    // is_ocean lets DT skip rendering stacked fluid, looked up by name so a rename falls back to the default
                    Property<?> isOceanProp = block.getStateDefinition().getProperty("is_ocean");
                    if (isOceanProp instanceof BooleanProperty boolProp) {
                        state = state.setValue(boolProp, Boolean.TRUE);
                    }
                    cachedDTFluid = state;
                }
            }
            return cachedDTFluid;
        }
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        BlockPos origin = context.origin();
        SimplexNoise simplex = AuroraciteLayerFeature.noiseFor(level.getSeed());
        BlockState dtFluid = getDTFluidState();
        boolean placeLiquid = !dtFluid.isAir() && DimensionalTearsCompat.oceanEnabled();

        int minY = level.getMinBuildHeight();
        if (loggedMinY != minY) {
            loggedMinY = minY;
            TheBeyond.LOGGER.debug("[AuroraciteLayerDTFeature] placing at minY={}", minY);
        }
        int chunkX = origin.getX() & ~15; // align to chunk
        int chunkZ = origin.getZ() & ~15;
        BlockState auroracite = BeyondBlocks.AURORACITE.get().defaultBlockState();
        BiomeSource source = context.chunkGenerator().getBiomeSource();
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        boolean placed = false;

        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int globalX = chunkX + x;
                int globalZ = chunkZ + z;

                double auroraNoise = simplex.getValue(globalX * 0.1, globalZ * 0.1);

                if (auroraNoise > 0.0 && AuroraciteFloor.at(source, globalX, globalZ)) {
                    if (placeLiquid) {
                        level.setBlock(mutable.set(globalX, minY, globalZ), dtFluid, 2);
                        level.setBlock(mutable.set(globalX, minY + 1, globalZ), auroracite, 2);
                        level.setBlock(mutable.set(globalX, minY + 2, globalZ), auroracite, 2);
                    } else {
                        level.setBlock(mutable.set(globalX, minY, globalZ), auroracite, 2);
                        level.setBlock(mutable.set(globalX, minY + 1, globalZ), auroracite, 2);
                    }
                    placed = true;
                } else if (placeLiquid) {
                    level.setBlock(mutable.set(globalX, minY, globalZ), dtFluid, 2);
                    level.setBlock(mutable.set(globalX, minY + 1, globalZ), dtFluid, 2);
                    placed = true;
                }
            }
        }

        return placed;
    }
}
