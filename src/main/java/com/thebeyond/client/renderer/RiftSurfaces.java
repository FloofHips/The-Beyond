package com.thebeyond.client.renderer;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.thebeyond.BeyondConfig;
import com.thebeyond.TheBeyond;
import com.thebeyond.client.compat.ShaderCompatLib;
import com.thebeyond.client.renderer.blockentities.ProjectorDeferredDecal;
import com.thebeyond.client.renderer.util.RiftDebris;
import com.thebeyond.client.renderer.util.RiftDots;
import com.thebeyond.client.renderer.util.RiftMesh;
import com.thebeyond.common.block.blockentities.MirrorBlockEntity;
import com.thebeyond.common.entity.RiftEntity;
import com.thebeyond.common.entity.util.rift.RiftLook;
import com.thebeyond.common.entity.util.rift.RiftShape;
import com.thebeyond.common.registry.BeyondShaders;
import it.unimi.dsi.fastutil.objects.Reference2ObjectMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.GlStateBackup;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.stream.IntStream;

/** Paints what each rift shows into its own textures, since shader packs drop foreign shaders drawn straight into the world. */
public final class RiftSurfaces {

    private static final float WALL_DEPTH = (float) RiftMesh.WALL_PIXELS / RiftDebris.PIXELS_PER_BLOCK;
    private static final float WALL_REACH = 2.0F;
    private static final int CLOCK_TICKS = 24000 * 20;
    private static final int KEPT_FRAMES = 600;
    private static final int RINGS = 4;
    private static final double MIRROR_REACH = 32.0D;
    private static final Matrix4f EVERYWHERE = new Matrix4f().zero();

    private static final Reference2ObjectMap<RiftEntity, Surface> SURFACES = new Reference2ObjectOpenHashMap<>();
    private static final BitSet NAMES = new BitSet();
    static final List<Drawn> DRAWN = new ArrayList<>();
    private static final Matrix4f PAINTED_VIEW = new Matrix4f();
    // one canvas for every sheet of every rift, so what is on it has to be used before the next sheet is painted
    @Nullable
    private static TextureTarget canvas;
    private static int frame;
    private static float zoom;
    private static float fogStart;
    private static float fogEnd;

    private RiftSurfaces() {
    }

    @Nullable
    public static Surface get(final RiftEntity rift) {
        Surface surface = SURFACES.get(rift);
        return surface != null && surface.painted && surface.shape == rift.getShape() ? surface : null;
    }

    static boolean isPaintedView(final Matrix4f modelView) {
        return PAINTED_VIEW.equals(modelView, 1.0E-5F);
    }

    static float partialTick(final RiftEntity rift, final DeltaTracker delta) {
        return delta.getGameTimeDeltaPartialTick(!rift.level().tickRateManager().isEntityFrozen(rift));
    }

    public static float clock(final RiftEntity rift, final float partialTick) {
        return (rift.tickCount % CLOCK_TICKS + partialTick) / 20.0F;
    }

    static float wallDepth(final float eyeToPlane) {
        return -WALL_DEPTH * Mth.clamp(eyeToPlane / WALL_REACH, -1.0F, 1.0F);
    }

    public static void paint(final Camera view, final Matrix4f modelView, final Frustum frustum, final DeltaTracker delta) {
        DRAWN.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || BeyondShaders.getRiftFrame() == null || BeyondShaders.getRiftPlace() == null
                || BeyondShaders.getRiftSheet() == null || ShaderCompatLib.isShadowPass()) {
            return;
        }
        frame++;
        PAINTED_VIEW.set(modelView);
        zoom = RenderSystem.getProjectionMatrix().getRow(1, new Vector3f()).length();
        // the shards come at the end of the view, when the fog is gone
        fogStart = RenderSystem.getShaderFogStart();
        fogEnd = RenderSystem.getShaderFogEnd();
        Vec3 camera = view.getPosition();
        List<RiftEntity> seen = new ArrayList<>();
        for (RiftEntity rift : RiftEntity.LOADED) {
            if (rift.level() == mc.level && rift.shouldRenderAtSqrDistance(rift.distanceToSqr(camera))
                    && (isReflected(rift, camera) || frustum.isVisible(rift.getBoundingBoxForCulling()))) {
                seen.add(rift);
            }
        }
        if (!seen.isEmpty()) {
            paint(seen, mc, camera, frustum, delta);
        }
        SURFACES.values().removeIf(surface -> {
            boolean unused = frame - surface.paintedFrame > KEPT_FRAMES;
            if (unused) {
                surface.free();
            }
            return unused;
        });
        if (SURFACES.isEmpty()) {
            freeCanvas();
        }
    }

    private static boolean isReflected(final RiftEntity rift, final Vec3 camera) {
        return !MirrorBlockEntity.LOADED.isEmpty() && (rift.distanceToSqr(camera) < Mth.square(MIRROR_REACH)
                || rift.closerThan(Minecraft.getInstance().player, MIRROR_REACH));
    }

    private static void paint(final List<RiftEntity> rifts, final Minecraft mc, final Vec3 camera, final Frustum frustum,
                              final DeltaTracker delta) {
        ShaderInstance previousShader = RenderSystem.getShader();
        int[] textures = {RenderSystem.getShaderTexture(0), RenderSystem.getShaderTexture(1), RenderSystem.getShaderTexture(2),
                RenderSystem.getShaderTexture(3)};
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z);
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.identity();
        RenderSystem.applyModelViewMatrix();
        GlStateBackup found = new GlStateBackup();
        RenderSystem.backupGlState(found);
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        RenderSystem.disableBlend();
        Matrix4f toScreen = new Matrix4f(projection).mul(PAINTED_VIEW);
        try {
            for (RiftEntity rift : rifts) {
                paint(rift, camera, frustum, toScreen, partialTick(rift, delta));
            }
        } catch (Exception e) {
            RenderFailureLog.error("[rift] surface render failed", e);
        } finally {
            RenderSystem.restoreGlState(found);
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
            for (int i = 0; i < textures.length; i++) {
                RenderSystem.setShaderTexture(i, textures[i]);
            }
            RenderSystem.setShader(() -> previousShader);
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    private static void paint(final RiftEntity rift, final Vec3 camera, final Frustum frustum, final Matrix4f toScreen,
                              final float partialTick) {
        Surface surface = keep(rift, partialTick);
        Vector3f eye = onLattice(rift, camera, partialTick);
        float seconds = clock(rift, partialTick);
        ShaderInstance frame = BeyondShaders.getRiftFrame();
        surface.frame.bindWrite(true);
        RenderSystem.setShaderTexture(0, surface.look.palette());
        surface.show(frame, eye, seconds);
        fill(frame);

        boolean finer = BeyondConfig.RIFT_DETAIL.get() == BeyondConfig.RiftDetail.FINER_NEARBY;
        float away = away(surface.shape, eye);
        float dots = finer ? RiftDots.perBlock(away, zoom) : RiftDots.FRAME_PIXELS;
        if (frustum.isVisible(rift.getBoundingBoxForCulling())) {
            Matrix4f onScreen = new Matrix4f(toScreen).mul(toLattice(rift, camera, partialTick).invert());
            float reach = finer ? RiftDots.halfSizeFrom(away) : Float.MAX_VALUE;
            List<RiftMesh.Cells> rings = surface.mesh.inSight(onScreen, surface.opening(), eye, reach, RINGS);
            for (int i = 0; i < RINGS; i++) {
                paint(surface, surface.sheets.get(i), onScreen, rings.get(i), dots / (1 << i), eye, seconds);
            }
        }
        if (!isReflected(rift, camera)) {
            surface.mirrored.clear();
        } else {
            RiftMesh.Cells all = surface.mesh.inSight(EVERYWHERE, surface.opening(), eye, Float.MAX_VALUE, 1).getFirst();
            paint(surface, surface.mirrored, EVERYWHERE, all, Math.min(dots, RiftDots.FRAME_PIXELS), eye, seconds);
        }
        surface.painted = true;
    }

    private static void paint(final Surface surface, final RiftSheet sheet, final Matrix4f onScreen, final RiftMesh.Cells cells,
                              final float dotsPerBlock, final Vector3f eye, final float seconds) {
        sheet.aim(onScreen, cells, dotsPerBlock);
        if (cells.isEmpty()) {
            return;
        }
        RiftDots dots = sheet.dots();
        ShaderInstance place = surface.programs == null ? BeyondShaders.getRiftPlace() : surface.programs.place();
        bind(canvas(dots), dots.columns(), dots.rows());
        RenderSystem.setShaderTexture(0, surface.look.palette());
        RenderSystem.setShaderTexture(2, surface.frame.getColorTextureId());
        surface.show(place, eye, seconds);
        sheet.show(place);
        surface.showInterior(place);
        fill(place);

        ShaderInstance both = BeyondShaders.getRiftSheet();
        bind(sheet.target(), dots.sheetWidth(), dots.sheetHeight());
        RenderSystem.setShaderTexture(0, surface.frame.getColorTextureId());
        RenderSystem.setShaderTexture(1, canvas.getColorTextureId());
        both.safeGetUniform("Corner").set((float) dots.left(), (float) dots.bottom());
        both.safeGetUniform("Texels").set((float) dots.parts(), (float) dots.across());
        fill(both);
    }

    private static float away(final RiftShape shape, final Vector3f eye) {
        return eye.distance(Mth.clamp(eye.x, 0.0F, (float) shape.width() / RiftShape.CELLS_PER_BLOCK),
                Mth.clamp(eye.y, 0.0F, (float) shape.height() / RiftShape.CELLS_PER_BLOCK), 0.0F);
    }

    static void bind(final TextureTarget target, final int width, final int height) {
        target.bindWrite(false);
        RenderSystem.viewport(0, 0, width, height);
    }

    private static void fill(final ShaderInstance shader) {
        RenderSystem.setShader(() -> shader);
        ProjectorDeferredDecal.drawFullscreen();
    }

    static TextureTarget canvas(final RiftDots dots) {
        canvas = RiftSheet.fit(canvas, dots.columns(), dots.rows());
        return canvas;
    }

    private static void freeCanvas() {
        if (canvas != null) {
            canvas.destroyBuffers();
            canvas = null;
        }
    }

    static Surface keep(final RiftEntity rift, final float partialTick) {
        Surface surface = SURFACES.get(rift);
        if (surface == null || surface.shape != rift.getShape()) {
            if (surface != null) {
                surface.free();
            }
            surface = new Surface(rift.getShape(), rift.getSeed(), rift.isInAir());
            SURFACES.put(rift, surface);
        }
        surface.paintedFrame = frame;
        surface.opening = rift.getOpening(partialTick);
        if (surface.look != rift.getLook()) {
            surface.wear(rift.getLook());
        }
        return surface;
    }

    private static Vector3f onLattice(final RiftEntity rift, final Vec3 point, final float partialTick) {
        Vec3 at = point.subtract(rift.getPosition(partialTick)).yRot(rift.getYRot() * Mth.DEG_TO_RAD);
        return new Vector3f((float) at.x + rift.getShape().width() * 0.5F / RiftShape.CELLS_PER_BLOCK,
                (float) at.y + (float) rift.getShape().floor() / RiftShape.CELLS_PER_BLOCK, (float) at.z);
    }

    static Matrix4f toLattice(final RiftEntity rift, final Vec3 camera, final float partialTick) {
        return new Matrix4f().translation(onLattice(rift, camera, partialTick)).rotateY(rift.getYRot() * Mth.DEG_TO_RAD);
    }

    static float clearOfFog(final float distance) {
        return 1.0F - (float) Mth.smoothstep(Mth.clamp(Mth.inverseLerp(distance, fogStart, fogEnd), 0.0F, 1.0F));
    }

    public static void release() {
        DRAWN.clear();
        SURFACES.values().forEach(Surface::free);
        SURFACES.clear();
        freeCanvas();
    }

    record Drawn(Surface surface, RenderType light, Matrix4f place, Vector3f eye, float seconds, float distance) {
    }

    public static final class Surface {
        private final RiftShape shape;
        private final int seed;
        private final RiftMesh mesh;
        private final RiftDebris debris;
        private final DynamicTexture steps;
        private final TextureTarget frame;
        private final int name;
        private final ResourceLocation frameTexture;
        private final List<RiftSheet> sheets;
        private final RiftSheet mirrored;
        private RiftLook look;
        @Nullable
        private RiftPainting painting;
        @Nullable
        private RiftPrograms programs;
        private float opening;
        private int paintedFrame;
        private boolean painted;

        private Surface(final RiftShape shape, final int seed, final boolean inAir) {
            this.shape = shape;
            this.seed = seed;
            this.mesh = new RiftMesh(shape, seed);
            this.debris = new RiftDebris(shape, seed, inAir);
            NativeImage image = new NativeImage(shape.width(), shape.height(), false);
            for (int y = 0; y < shape.height(); y++) {
                for (int x = 0; x < shape.width(); x++) {
                    image.setPixelRGBA(x, y, 0xFF000000 | this.mesh.glowStepAt(x, y) << 8 | shape.stepAt(x, y));
                }
            }
            this.steps = new DynamicTexture(image);
            this.frame = new TextureTarget(this.mesh.textureWidth(), this.mesh.textureHeight(), false, Minecraft.ON_OSX);
            // names are used again, or the render types that the game keeps for each of them would pile up
            this.name = NAMES.nextClearBit(0);
            NAMES.set(this.name);
            FboTexture view = new FboTexture();
            view.setId(this.frame.getColorTextureId());
            this.frameTexture = this.texture("frame");
            Minecraft.getInstance().getTextureManager().register(this.frameTexture, view);
            this.sheets = IntStream.range(0, RINGS).mapToObj(ring -> new RiftSheet(this.texture("ring" + ring))).toList();
            this.mirrored = new RiftSheet(this.texture("mirrored"));
        }

        private ResourceLocation texture(final String part) {
            return ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "dynamic/rift/" + this.name + "/" + part);
        }

        public RiftMesh mesh() {
            return this.mesh;
        }

        public RiftDebris debris() {
            return this.debris;
        }

        List<RiftSheet> sheets() {
            return this.sheets;
        }

        RiftSheet mirrored() {
            return this.mirrored;
        }

        ResourceLocation frameTexture() {
            return this.frameTexture;
        }

        int steps() {
            return this.steps.getId();
        }

        int seed() {
            return this.seed;
        }

        RiftLook look() {
            return this.look;
        }

        @Nullable
        RiftPrograms programs() {
            return this.programs;
        }

        private void wear(final RiftLook look) {
            this.look = look;
            this.painting = RiftPainting.find(look.interior());
            this.programs = this.painting == null ? RiftPrograms.of(look.interior()) : null;
            if (this.painting == null && this.programs == null && look.computedIndex() < 0) {
                TheBeyond.LOGGER.warn("[rift] no active resource pack draws the interior {}, islands take its place", look.interior());
            }
        }

        void show(final ShaderInstance shader, final Vector3f eye, final float seconds) {
            RenderSystem.setShaderTexture(1, this.steps());
            shader.safeGetUniform("Eye").set(eye.x, eye.y, eye.z);
            shader.safeGetUniform("Opening").set(this.opening);
            shader.safeGetUniform("Clock").set(seconds);
            shader.safeGetUniform("Seed").set(this.seed);
        }

        void showInterior(final ShaderInstance shader) {
            shader.safeGetUniform("Interior").set(this.painting != null ? -1 : Math.max(this.look.computedIndex(), 0));
            if (this.painting != null) {
                this.painting.show(shader);
            } else if (this.programs != null && this.programs.image() != null) {
                RenderSystem.setShaderTexture(3, this.programs.image());
            }
        }

        public int opening() {
            return (int) this.opening;
        }

        float exactOpening() {
            return this.opening;
        }

        private void free() {
            Minecraft.getInstance().getTextureManager().release(this.frameTexture);
            this.steps.close();
            this.frame.destroyBuffers();
            this.sheets.forEach(RiftSheet::free);
            this.mirrored.free();
            NAMES.clear(this.name);
        }
    }
}
