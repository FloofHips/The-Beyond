package com.thebeyond.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.thebeyond.common.worldgen.FloaterStones;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(OreFeature.class)
public abstract class OreFeatureMixin {
    @ModifyExpressionValue(method = "doPlace", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/WorldGenLevel;ensureCanWrite(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean the_beyond$spareFloaterStone(boolean writable, @Local(argsOnly = true) WorldGenLevel level,
            @Local BlockPos.MutableBlockPos pos) {
        return writable && !FloaterStones.isStone(level, pos);
    }
}
