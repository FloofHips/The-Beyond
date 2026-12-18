package com.thebeyond.mixin;

import com.thebeyond.TheBeyond;
import com.thebeyond.common.registry.BeyondBlocks;
import com.thebeyond.common.worldgen.AuroraciteFloor;
import com.thebeyond.common.worldgen.features.AuroraciteLayerFeature;
import com.thebeyond.compat.dt.DimensionalTearsCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicBoolean;

/** Safety-net auroracite floor for End chunks Beyond does not generate, injected at the tail of any generator. */
@Mixin(ChunkGenerator.class)
public abstract class AuroraciteLayerFillMixin {

    private static final ResourceLocation DT_FLUID_ID = ResourceLocation.parse("dimensional_tears:dimensional_tears");

    private static volatile Boolean dtLoaded;
    private static volatile BlockState cachedDTFluid;

    private static final AtomicBoolean LOGGED_FIRST_FIRE = new AtomicBoolean(false);

    @Inject(
            method = "applyBiomeDecoration(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/StructureManager;)V",
            at = @At("TAIL")
    )
    private void the_beyond$fillAuroraciteFloor(
            WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager,
            CallbackInfo ci) {

        if (level.getLevel().dimension() != Level.END) return;

        SimplexNoise noise = AuroraciteLayerFeature.noiseFor(level.getSeed());

        final int minY = level.getMinBuildHeight();
        final int chunkX = chunk.getPos().getMinBlockX();
        final int chunkZ = chunk.getPos().getMinBlockZ();

        final BlockState auroracite = BeyondBlocks.AURORACITE.get().defaultBlockState();
        final boolean hasDT = isDTLoaded();
        final BlockState dtFluid = hasDT ? getDTFluidState() : Blocks.AIR.defaultBlockState();
        final boolean placeLiquid = hasDT && !dtFluid.isAir() && DimensionalTearsCompat.oceanEnabled();
        final BiomeSource source = ((ChunkGenerator) (Object) this).getBiomeSource();

        if (LOGGED_FIRST_FIRE.compareAndSet(false, true)) {
            TheBeyond.LOGGER.debug(
                    "[AuroraciteLayerFillMixin] first fire: minY={}, dtLoaded={}, dtFluidAir={}",
                    minY, hasDT, dtFluid.isAir());
        }

        final BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                final int globalX = chunkX + x;
                final int globalZ = chunkZ + z;
                final double n = noise.getValue(globalX * 0.1, globalZ * 0.1);

                if (n > 0.0 && AuroraciteFloor.at(source, globalX, globalZ)) {
                    if (placeLiquid) {
                        the_beyond$placeFluid(chunk, mutable.set(globalX, minY, globalZ), dtFluid);
                        the_beyond$placeAuroracite(chunk, mutable.set(globalX, minY + 1, globalZ), auroracite);
                        the_beyond$placeAuroracite(chunk, mutable.set(globalX, minY + 2, globalZ), auroracite);
                        the_beyond$stripVegetation(chunk, mutable.set(globalX, minY + 3, globalZ));
                    } else {
                        the_beyond$placeAuroracite(chunk, mutable.set(globalX, minY, globalZ), auroracite);
                        the_beyond$placeAuroracite(chunk, mutable.set(globalX, minY + 1, globalZ), auroracite);
                        the_beyond$stripVegetation(chunk, mutable.set(globalX, minY + 2, globalZ));
                    }
                } else if (placeLiquid) {
                    the_beyond$placeFluid(chunk, mutable.set(globalX, minY, globalZ), dtFluid);
                    the_beyond$placeFluid(chunk, mutable.set(globalX, minY + 1, globalZ), dtFluid);
                }
            }
        }
    }

    private static void the_beyond$placeAuroracite(ChunkAccess chunk, BlockPos pos, BlockState auroracite) {
        if (!chunk.getBlockState(pos).is(BeyondBlocks.AURORACITE.get())) {
            chunk.setBlockState(pos, auroracite, false);
        }
    }

    private static void the_beyond$placeFluid(ChunkAccess chunk, BlockPos pos, BlockState dtFluid) {
        BlockState existing = chunk.getBlockState(pos);
        if (!existing.is(BeyondBlocks.AURORACITE.get()) && existing.getBlock() != dtFluid.getBlock()) {
            chunk.setBlockState(pos, dtFluid, false);
        }
    }

    private static void the_beyond$stripVegetation(ChunkAccess chunk, BlockPos pos) {
        BlockState state = chunk.getBlockState(pos);
        if (!state.isAir() && !state.isSolid()) {
            chunk.setBlockState(pos, Blocks.AIR.defaultBlockState(), false);
        }
    }

    private static boolean isDTLoaded() {
        Boolean cached = dtLoaded;
        if (cached != null) return cached;
        synchronized (AuroraciteLayerFillMixin.class) {
            if (dtLoaded == null) {
                ModList list = ModList.get();
                dtLoaded = list != null && list.isLoaded("dimensional_tears");
            }
            return dtLoaded;
        }
    }

    /** Sets {@code is_ocean=true} when present (enables DT's skipRendering optimisation). Air if DT is absent. */
    private static BlockState getDTFluidState() {
        BlockState cached = cachedDTFluid;
        if (cached != null) return cached;
        synchronized (AuroraciteLayerFillMixin.class) {
            if (cachedDTFluid == null) {
                Block block = BuiltInRegistries.BLOCK.get(DT_FLUID_ID);
                if (block == null || block == Blocks.AIR) {
                    cachedDTFluid = Blocks.AIR.defaultBlockState();
                } else {
                    BlockState state = block.defaultBlockState();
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
}
