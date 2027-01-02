package com.thebeyond.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thebeyond.api.worldgen.BeyondTerrainState;
import com.thebeyond.common.registry.BeyondTags;
import com.thebeyond.common.worldgen.BeyondEndChunkGenerator;
import com.thebeyond.common.worldgen.FloaterHeight;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

@Mixin(Structure.class)
public abstract class FloaterBesideIslandMixin {
    @ModifyReturnValue(method = "findValidGenerationPoint", at = @At("RETURN"))
    private Optional<Structure.GenerationStub> the_beyond$besideAnIsland(Optional<Structure.GenerationStub> found,
            Structure.GenerationContext context) {
        if (found.isEmpty() || !BeyondTerrainState.isActive()
                || !(context.chunkGenerator() instanceof BeyondEndChunkGenerator generator)) return found;
        if (!context.registryAccess().registryOrThrow(Registries.STRUCTURE).wrapAsHolder((Structure) (Object) this)
                .is(BeyondTags.FLOATS_BESIDE_ISLANDS)) return found;
        generator.computeNoisesIfNotPresent(context.randomState());
        return Optional.of(FloaterHeight.besideIsland(found.get(), context.heightAccessor()));
    }
}
