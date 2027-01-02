package com.thebeyond.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thebeyond.client.renderer.FabulousLayers;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
public abstract class MinecraftLayersMixin {
    @ModifyReturnValue(method = "useShaderTransparency", at = @At("RETURN"))
    private static boolean the_beyond$hideLayers(boolean layered) {
        return layered && !FabulousLayers.areHidden();
    }
}
