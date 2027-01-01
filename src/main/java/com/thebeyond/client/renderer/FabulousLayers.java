package com.thebeyond.client.renderer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import org.jetbrains.annotations.Nullable;

public final class FabulousLayers {
    private static final Layers NONE = new Layers(null, null, null, null, null, null);
    private static boolean hidden;

    private FabulousLayers() {
    }

    public static boolean areHidden() {
        return hidden;
    }

    @Nullable
    public static Layers hide() {
        if (hidden) {
            return null;
        }
        Layers had = holder().the_beyond$swapLayers(NONE);
        hidden = true;
        return had;
    }

    public static void show(@Nullable Layers layers) {
        if (layers != null) {
            holder().the_beyond$swapLayers(layers);
            hidden = false;
        }
    }

    private static Holder holder() {
        return (Holder) Minecraft.getInstance().levelRenderer;
    }

    public record Layers(PostChain chain, RenderTarget translucent, RenderTarget itemEntity, RenderTarget particles,
                         RenderTarget weather, RenderTarget clouds) {
    }

    public interface Holder {
        Layers the_beyond$swapLayers(Layers with);
    }
}
