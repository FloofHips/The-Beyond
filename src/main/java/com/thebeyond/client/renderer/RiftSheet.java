package com.thebeyond.client.renderer;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.thebeyond.client.renderer.util.RiftDots;
import com.thebeyond.client.renderer.util.RiftMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

import javax.annotation.Nullable;

/** The finished picture of the cells in sight, the frame over the place. Walls, glow and motes only need the frame. */
final class RiftSheet {

    private static final int SIZE_STEP = 256;

    private final ResourceLocation texture;
    private final FboTexture view = new FboTexture();
    private final Matrix4f onScreen = new Matrix4f();
    @Nullable
    private TextureTarget target;
    @Nullable
    private RiftMesh.Cells cells;
    @Nullable
    private RiftDots dots;

    RiftSheet(final ResourceLocation texture) {
        this.texture = texture;
        Minecraft.getInstance().getTextureManager().register(texture, this.view);
    }

    static TextureTarget fit(@Nullable final TextureTarget now, final int width, final int height) {
        if (now != null && now.width >= width && now.height >= height) {
            return now;
        }
        // never smaller than before, or a player who walks to and fro would make a new texture at every other step
        int wide = now == null ? width : Math.max(width, now.width);
        int high = now == null ? height : Math.max(height, now.height);
        TextureTarget larger = new TextureTarget(Mth.roundToward(wide, SIZE_STEP), Mth.roundToward(high, SIZE_STEP), false,
                Minecraft.ON_OSX);
        if (now != null) {
            now.destroyBuffers();
        }
        return larger;
    }

    void aim(final Matrix4f onScreen, final RiftMesh.Cells cells, final float dotsPerBlock) {
        this.onScreen.set(onScreen);
        this.cells = cells;
        this.dots = cells.isEmpty() ? null : RiftDots.over(cells, dotsPerBlock);
    }

    TextureTarget target() {
        this.target = fit(this.target, this.dots.sheetWidth(), this.dots.sheetHeight());
        this.view.setId(this.target.getColorTextureId());
        return this.target;
    }

    boolean isEmpty() {
        return this.target == null || this.cells == null || this.cells.isEmpty();
    }

    ResourceLocation texture() {
        return this.texture;
    }

    RiftMesh.Cells cells() {
        return this.cells;
    }

    RiftDots dots() {
        return this.dots;
    }

    RiftMesh.Layout layout() {
        return this.dots.onSheet(this.target.width, this.target.height);
    }

    void show(final ShaderInstance shader) {
        shader.safeGetUniform("Dots").set(this.dots.perBlock());
        shader.safeGetUniform("Grain").set(this.dots.grain());
        shader.safeGetUniform("Corner").set((float) this.dots.left(), (float) this.dots.bottom());
        shader.safeGetUniform("Ring").set(this.cells.from(), this.cells.to());
        shader.safeGetUniform("OnScreen").set(this.onScreen);
    }

    void clear() {
        this.cells = null;
        if (this.target != null) {
            this.target.destroyBuffers();
            this.target = null;
            this.view.setId(-1);
        }
    }

    void free() {
        this.clear();
        Minecraft.getInstance().getTextureManager().release(this.texture);
    }
}
