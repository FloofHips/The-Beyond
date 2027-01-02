package com.thebeyond.mixin.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.thebeyond.client.renderer.FabulousLayers;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.PostChain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererLayersMixin implements FabulousLayers.Holder {
    @Shadow
    private PostChain transparencyChain;
    @Shadow
    private RenderTarget translucentTarget;
    @Shadow
    private RenderTarget itemEntityTarget;
    @Shadow
    private RenderTarget particlesTarget;
    @Shadow
    private RenderTarget weatherTarget;
    @Shadow
    private RenderTarget cloudsTarget;

    @Override
    public FabulousLayers.Layers the_beyond$swapLayers(FabulousLayers.Layers with) {
        FabulousLayers.Layers had = new FabulousLayers.Layers(transparencyChain, translucentTarget, itemEntityTarget,
                particlesTarget, weatherTarget, cloudsTarget);
        transparencyChain = with.chain();
        translucentTarget = with.translucent();
        itemEntityTarget = with.itemEntity();
        particlesTarget = with.particles();
        weatherTarget = with.weather();
        cloudsTarget = with.clouds();
        return had;
    }
}
