package com.thebeyond.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thebeyond.api.worldgen.BeyondClearings;
import com.thebeyond.api.worldgen.FeatureGuard;
import com.thebeyond.common.worldgen.BeyondEndChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ConfiguredFeature.class)
public abstract class FeatureInstanceScopeMixin {
    @Shadow @Final private Feature<?> feature;

    @WrapMethod(method = "place")
    private boolean the_beyond$scopeFeatureInstance(WorldGenLevel reader, ChunkGenerator generator,
            RandomSource random, BlockPos pos, Operation<Boolean> original) {
        if (feature == Feature.END_GATEWAY && generator instanceof BeyondEndChunkGenerator
                && BeyondClearings.isClear(pos.getX(), pos.getY(), pos.getZ())) return false;
        FeatureGuard.enterFeature();
        try {
            return original.call(reader, generator, random, pos);
        } finally {
            FeatureGuard.exitFeature();
        }
    }
}
