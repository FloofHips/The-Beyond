package com.thebeyond.mixin;

import com.thebeyond.common.worldgen.FloaterStones;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Supplier;

@Mixin(WorldGenRegion.class)
public abstract class FloaterStonesMixin implements FloaterStones.Keeper {
    @Shadow @Nullable private Supplier<String> currentlyGenerating;
    @Unique private Long2ObjectMap<String> the_beyond$stones;

    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("HEAD"), cancellable = true)
    private void the_beyond$spareFloaterStone(BlockPos pos, BlockState state, int flags, int maxUpdateDepth,
            CallbackInfoReturnable<Boolean> cir) {
        if (currentlyGenerating == null) return;
        String owner = the_beyond$stoneOwner(pos);
        if (owner != null && !owner.equals(currentlyGenerating.get())) cir.setReturnValue(false);
    }

    @Override
    public String the_beyond$stoneOwner(BlockPos pos) {
        if (the_beyond$stones == null) the_beyond$stones = FloaterStones.near((WorldGenRegion) (Object) this);
        return the_beyond$stones.get(pos.asLong());
    }
}
