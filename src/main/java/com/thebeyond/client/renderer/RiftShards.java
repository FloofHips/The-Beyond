package com.thebeyond.client.renderer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.thebeyond.client.compat.ShaderCompatLib;
import com.thebeyond.client.renderer.util.RiftDebris;
import com.thebeyond.client.renderer.util.RiftMesh;
import com.thebeyond.common.registry.BeyondShaders;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.floats.FloatList;
import it.unimi.dsi.fastutil.ints.IntArrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.GlStateBackup;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import javax.annotation.Nullable;
import java.util.List;

public final class RiftShards {

    private static final float SHRINK_DISTANCE = 0.7F;
    private static final float NEAREST = 0.05F;
    private static final float SMEAR_REACH = 0.4F;
    private static final int GLOW_PIXELS = 4;
    private static final int STRETCH_PIXELS = 12;
    private static final float OFF_THE_GROUND = 1.0F / 64.0F;
    private static final int FIRST_LAYER = 2;

    @Nullable
    private static TextureTarget scene;
    @Nullable
    private static TextureTarget particles;

    private final Matrix4f toScreen;
    private final BufferBuilder out;
    private final Vector4f point = new Vector4f();
    private final FloatList distances = new FloatArrayList();
    private float readLeft = 1.0F;
    private float readBottom = 1.0F;
    private float readRight;
    private float readTop;

    private RiftShards(final Matrix4f toScreen, final BufferBuilder out) {
        this.toScreen = toScreen;
        this.out = out;
    }

    public static void draw(final RenderLevelStageEvent event) {
        ShaderInstance shader = BeyondShaders.getRiftShard();
        if (shader == null || RiftSurfaces.DRAWN.isEmpty() || ShaderCompatLib.isShadowPass()) {
            return;
        }
        List<RiftSurfaces.Drawn> rifts = RiftSurfaces.DRAWN;
        int from = 0;
        // the farthest come first, so the draws split where the palette changes instead of gathering equal ones
        for (int to = 1; to <= rifts.size(); to++) {
            ResourceLocation palette = rifts.get(from).surface().look().palette();
            if (to == rifts.size() || !palette.equals(rifts.get(to).surface().look().palette())) {
                draw(event, shader, palette, rifts.subList(from, to));
                from = to;
            }
        }
    }

    private static void draw(final RenderLevelStageEvent event, final ShaderInstance shader, final ResourceLocation palette,
                             final List<RiftSurfaces.Drawn> rifts) {
        Minecraft mc = Minecraft.getInstance();
        BufferBuilder out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
        RiftShards shards = new RiftShards(new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix()), out);
        for (RiftSurfaces.Drawn drawn : rifts) {
            drawn.surface().debris().shards(drawn.seconds(), drawn.surface().opening(),
                    (x, y, z, columns, rows, wide, tall, fromX, fromY, smear, hue, sides) ->
                            shards.add(drawn, x, y, z, columns, rows, wide, tall, fromX, fromY, smear, hue, sides));
        }
        MeshData mesh = out.build();
        if (mesh == null) {
            return;
        }
        GlStateBackup found = new GlStateBackup();
        RenderSystem.backupGlState(found);
        shards.copyScene(mc.getMainRenderTarget());
        // in Fabulous main has lost its depth by now, so the shader asks each layer for its own
        LevelRenderer level = event.getLevelRenderer();
        RenderTarget[] layers = {level.getTranslucentTarget(), level.getItemEntityTarget(),
                particles == null ? level.getParticlesTarget() : particles, level.getCloudsTarget()};
        boolean layered = layers[0] != null;
        shader.safeGetUniform("Layered").set(layered ? 1 : 0);

        ShaderInstance previousShader = RenderSystem.getShader();
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(event.getProjectionMatrix(), VertexSorting.DISTANCE_TO_ORIGIN);
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.set(event.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        RenderSystem.enableBlend();
        // the alpha of a pixel only says how much of the view it hides, so light and panes go in one draw
        RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(layered ? GL11.GL_ALWAYS : GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.setShader(() -> shader);
        RenderSystem.setShaderTexture(0, scene.getColorTextureId());
        RenderSystem.setShaderTexture(1, palette);
        for (int i = 0; i < layers.length; i++) {
            RenderSystem.setShaderTexture(FIRST_LAYER + i, layered ? layers[i].getDepthTextureId() : 0);
        }
        try (ByteBufferBuilder order = new ByteBufferBuilder(mesh.drawState().indexCount() * Integer.BYTES)) {
            mesh.sortQuads(order, shards::farthestFirst);
            BufferUploader.drawWithShader(mesh);
        } finally {
            for (int i = 0; i < FIRST_LAYER + layers.length; i++) {
                RenderSystem.setShaderTexture(i, 0);
            }
            RenderSystem.restoreGlState(found);
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
            RenderSystem.setShader(() -> previousShader);
        }
    }

    static void keepParticles(final RenderTarget layer) {
        if (particles != null && (particles.width != layer.width || particles.height != layer.height
                || particles.isStencilEnabled() != layer.isStencilEnabled())) {
            particles.destroyBuffers();
            particles = null;
        }
        if (particles == null) {
            particles = new TextureTarget(layer.width, layer.height, true, Minecraft.ON_OSX);
            if (layer.isStencilEnabled()) {
                particles.enableStencil();
            }
        }
        // copied before the light of the rifts writes its depth there, or that light would hide the shards behind it
        particles.copyDepthFrom(layer);
    }

    private void copyScene(final RenderTarget main) {
        if (scene == null) {
            scene = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
            scene.setFilterMode(GL11.GL_LINEAR);
        } else if (scene.width != main.width || scene.height != main.height) {
            scene.resize(main.width, main.height, Minecraft.ON_OSX);
            scene.setFilterMode(GL11.GL_LINEAR);
        }
        int x0 = Mth.clamp(Mth.floor(this.readLeft * main.width) - 2, 0, main.width);
        int y0 = Mth.clamp(Mth.floor(this.readBottom * main.height) - 2, 0, main.height);
        int x1 = Mth.clamp(Mth.ceil(this.readRight * main.width) + 2, 0, main.width);
        int y1 = Mth.clamp(Mth.ceil(this.readTop * main.height) + 2, 0, main.height);
        RenderSystem.disableScissor();
        if (x0 < x1 && y0 < y1) {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, scene.frameBufferId);
            GlStateManager._glBlitFrameBuffer(x0, y0, x1, y1, x0, y0, x1, y1, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        }
        main.bindWrite(true);
    }

    private void add(final RiftSurfaces.Drawn drawn, final float x, final float y, final float z, final int columns, final int rows,
                     final float wide, final float tall, final float fromX, final float fromY, final boolean smear, final int hue, final int sides) {
        Matrix4f place = drawn.place();
        place.transform(this.point.set(x, y, z, 1.0F));
        float distance = Mth.sqrt(this.point.x * this.point.x + this.point.y * this.point.y + this.point.z * this.point.z);
        float size = Mth.clamp((distance - SHRINK_DISTANCE) / SHRINK_DISTANCE, 0.0F, 1.0F);
        float width = size * wide * columns / RiftDebris.PIXELS_PER_BLOCK;
        float height = size * tall * rows / RiftDebris.PIXELS_PER_BLOCK;
        if (width <= 0.0F || height <= 0.0F) {
            return;
        }
        float ahead = this.project(place, x, y, z);
        float middleX = this.point.x;
        float middleY = this.point.y;
        ahead = Math.min(ahead, this.project(place, fromX, fromY, z));
        float shiftX = this.point.x - middleX;
        float shiftY = this.point.y - middleY;

        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int corner = 0; corner < 4; corner++) {
            ahead = Math.min(ahead, this.project(place, x + ((corner & 1) - 0.5F) * width, y + ((corner >> 1) - 0.5F) * height, z));
            x0 = Math.min(x0, this.point.x);
            y0 = Math.min(y0, this.point.y);
            x1 = Math.max(x1, this.point.x);
            y1 = Math.max(y1, this.point.y);
        }
        float shown = RiftSurfaces.clearOfFog(distance) * Mth.clamp((ahead - NEAREST) / SHRINK_DISTANCE, 0.0F, 1.0F);
        if (shown <= 0.0F) {
            return;
        }
        float marginX = smear ? SMEAR_REACH * (x1 - x0) : 0.0F;
        float marginY = smear ? SMEAR_REACH * (y1 - y0) : 0.0F;
        x0 = Math.max(x0, 0.0F);
        y0 = Math.max(y0, 0.0F);
        x1 = Math.min(x1, 1.0F);
        y1 = Math.min(y1, 1.0F);
        if (x0 < x1 && y0 < y1) {
            shiftX = Mth.clamp(shiftX, -x0, 1.0F - x1);
            shiftY = Mth.clamp(shiftY, -y0, 1.0F - y1);
            this.readLeft = Math.min(this.readLeft, x0 + shiftX - marginX);
            this.readBottom = Math.min(this.readBottom, y0 + shiftY - marginY);
            this.readRight = Math.max(this.readRight, x1 + shiftX + marginX);
            this.readTop = Math.max(this.readTop, y1 + shiftY + marginY);
        }

        Shard shard = new Shard(place, distance, shiftX, shiftY, Math.max(1, (int) (shown * 255.0F)) * (smear ? -1 : 1));
        float left = x - 0.5F * width;
        float right = x + 0.5F * width;
        float bottom = y - 0.5F * height;
        float top = y + 0.5F * height;
        this.quad(shard, left, bottom, z, right, top, z, columns, rows, hue);
        if (smear || sides == 0) {
            return;
        }
        int look = hue | sides << 4;
        float back = z + size * wide * tall * RiftSurfaces.wallDepth(drawn.eye().z - z) * STRETCH_PIXELS / RiftMesh.WALL_PIXELS;
        boolean upright = (sides & (RiftDebris.LEFT | RiftDebris.RIGHT)) != 0;
        float sideX = (sides & RiftDebris.LEFT) != 0 ? left : right;
        boolean seenFromOutside = (drawn.eye().x - sideX) * (sideX - x) > 0.0F;
        if (upright && !seenFromOutside) {
            this.quad(shard, sideX, bottom, z, sideX, top, back, rows, STRETCH_PIXELS, look);
        }
        if ((sides & (RiftDebris.BOTTOM | RiftDebris.TOP)) != 0) {
            // a pane at rest touches the ground, and there the strip would flicker against the block
            float sideY = (sides & RiftDebris.BOTTOM) != 0 ? bottom + OFF_THE_GROUND : top;
            this.quad(shard, left, sideY, z, right, sideY, back, columns, STRETCH_PIXELS, look);
        }
        if (upright && seenFromOutside) {
            this.quad(shard, sideX, bottom, z, sideX, top, back, rows, STRETCH_PIXELS, look);
        }
        float glowX = GLOW_PIXELS * width / columns;
        float glowY = GLOW_PIXELS * height / rows;
        this.quad(shard, left - glowX, bottom - glowY, z, right + glowX, top + glowY, z, columns, rows, look | GLOW_PIXELS << 8);
    }

    private void quad(final Shard shard, final float x0, final float y0, final float z0, final float x1, final float y1, final float z1,
                      final int columns, final int rows, final int look) {
        this.distances.add(shard.distance);
        int margin = look >> 8;
        for (int corner = 0; corner < 4; corner++) {
            boolean along = corner == 1 || corner == 2;
            boolean across = corner >= 2;
            // on the left and right sides a strip has no width, so it is its height that runs along
            shard.place.transform(this.point.set(along ? x1 : x0, (x0 == x1 ? along : across) ? y1 : y0, across ? z1 : z0, 1.0F));
            this.out.addVertex(this.point.x, this.point.y, this.point.z)
                    .setColor(along ? columns + 2 * margin : 0, across ? rows + 2 * margin : 0, columns, rows)
                    .setUv(shard.shiftX, shard.shiftY)
                    .setUv2(shard.alpha, look);
        }
    }

    private int[] farthestFirst(final Vector3f[] middles) {
        int[] quads = new int[middles.length];
        for (int i = 0; i < quads.length; i++) {
            quads[i] = i;
        }
        // by shard and not by quad, or the glass of a shard would cover its own strips
        IntArrays.mergeSort(quads, (a, b) -> Float.compare(this.distances.getFloat(b), this.distances.getFloat(a)));
        return quads;
    }

    private float project(final Matrix4f place, final float x, final float y, final float z) {
        this.toScreen.transform(place.transform(this.point.set(x, y, z, 1.0F)));
        float ahead = this.point.w;
        this.point.x = this.point.x / Math.max(ahead, NEAREST) * 0.5F + 0.5F;
        this.point.y = this.point.y / Math.max(ahead, NEAREST) * 0.5F + 0.5F;
        return ahead;
    }

    public static void release() {
        if (scene != null) {
            scene.destroyBuffers();
            scene = null;
        }
        if (particles != null) {
            particles.destroyBuffers();
            particles = null;
        }
    }

    private record Shard(Matrix4f place, float distance, float shiftX, float shiftY, int alpha) {
    }
}
