package com.thebeyond.mixin.compat.distanthorizons;

import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiDistantGeneratorMode;
import com.seibel.distanthorizons.api.objects.data.IDhApiFullDataSource;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.IServerLevelWrapper;
import com.thebeyond.compat.distanthorizons.FarIslandColumns;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.common.wrappers.worldGeneration.DhRoughSurfaceGenerator_neoforge", remap = false)
public abstract class DhRoughSurfaceGeneratorMixin {
    @Shadow
    @Final
    private IServerLevelWrapper serverLevelWrapper;

    @Inject(method = "generateSurface", at = @At("HEAD"), cancellable = true)
    private void the_beyond$layeredColumns(int chunkPosMinX, int chunkPosMinZ, int posX, int posZ, byte detailLevel,
            IDhApiFullDataSource section, EDhApiDistantGeneratorMode generatorMode, Consumer<IDhApiFullDataSource> resultConsumer,
            CallbackInfo ci) {
        if (FarIslandColumns.fill(serverLevelWrapper, chunkPosMinX * 16, chunkPosMinZ * 16, 1 << detailLevel, section)) {
            resultConsumer.accept(section);
            ci.cancel();
        }
    }
}
