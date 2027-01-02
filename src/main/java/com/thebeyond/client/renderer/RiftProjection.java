package com.thebeyond.client.renderer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.thebeyond.client.renderer.blockentities.ProjectorDeferredDecal;
import com.thebeyond.client.renderer.blockentities.ProjectorDepthMap;
import com.thebeyond.client.renderer.blockentities.ProjectorRenderer;
import com.thebeyond.client.renderer.util.RiftDots;
import com.thebeyond.common.entity.RiftEntity;
import com.thebeyond.common.registry.BeyondShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.GlStateBackup;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The light of a projector that enters a rift lights nothing behind it, and its picture lands on the solid blocks inside. */
public final class RiftProjection {

    private static final int MOST_IN_THE_WAY = 4;
    private static final int FIRST_UNIT = 4;
    private static final String[] SPACES = {"RiftSpace0", "RiftSpace1", "RiftSpace2", "RiftSpace3"};

    private static final List<Beam> BEAMS = new ArrayList<>();

    private RiftProjection() {
    }

    private record Gate(RiftSurfaces.Surface surface, Matrix4f toLattice, float seconds, double distance) {
    }

    private record Beam(ProjectorDepthMap.Active projector, List<Gate> gates) {
    }

    /** Rifts out of sight count too, since the wall that they keep dark can be in sight. */
    public static void gather(final RenderLevelStageEvent event) {
        BEAMS.clear();
        Minecraft mc = Minecraft.getInstance();
        if (RiftEntity.LOADED.isEmpty()) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        for (ProjectorDepthMap.Active projector : ProjectorDepthMap.activeThisFrame()) {
            FrustumIntersection cone = new FrustumIntersection(projector.vp());
            Vec3 lens = new Vec3(projector.eyeRel());
            List<Gate> gates = new ArrayList<>();
            for (RiftEntity rift : RiftEntity.LOADED) {
                AABB box = rift.getBoundingBoxForCulling().move(camera.reverse());
                if (rift.level() == mc.level && cone.testAab((float) box.minX, (float) box.minY, (float) box.minZ,
                        (float) box.maxX, (float) box.maxY, (float) box.maxZ)) {
                    float partialTick = RiftSurfaces.partialTick(rift, event.getPartialTick());
                    gates.add(new Gate(RiftSurfaces.keep(rift, partialTick), RiftSurfaces.toLattice(rift, camera, partialTick),
                            RiftSurfaces.clock(rift, partialTick), box.distanceToSqr(lens)));
                }
            }
            if (!gates.isEmpty()) {
                gates.sort(Comparator.comparingDouble(Gate::distance));
                BEAMS.add(new Beam(projector, gates));
            }
        }
    }

    public static void block(final ShaderInstance decal, final ProjectorDepthMap.Active projector) {
        List<Gate> gates = List.of();
        for (Beam beam : BEAMS) {
            if (beam.projector == projector) {
                gates = beam.gates;
            }
        }
        block(decal, gates, null);
    }

    private static void block(final ShaderInstance shader, final List<Gate> gates, @Nullable final Gate lit) {
        float[] openings = new float[MOST_IN_THE_WAY];
        float[] clocks = new float[MOST_IN_THE_WAY];
        int[] seeds = new int[MOST_IN_THE_WAY];
        int count = 0;
        for (Gate gate : gates) {
            if (gate != lit && count < MOST_IN_THE_WAY) {
                Matrix4f space = lit == null ? gate.toLattice : new Matrix4f(lit.toLattice).invert().mulLocal(gate.toLattice);
                shader.safeGetUniform(SPACES[count]).set(space);
                RenderSystem.setShaderTexture(FIRST_UNIT + count, gate.surface.steps());
                openings[count] = gate.surface.exactOpening();
                clocks[count] = gate.seconds;
                seeds[count++] = gate.surface.seed();
            }
        }
        shader.safeGetUniform("Rifts").set(count);
        if (count > 0) {
            shader.safeGetUniform("RiftOpenings").set(openings[0], openings[1], openings[2], openings[3]);
            shader.safeGetUniform("RiftClocks").set(clocks[0], clocks[1], clocks[2], clocks[3]);
            shader.safeGetUniform("RiftSeeds").set(seeds[0], seeds[1], seeds[2], seeds[3]);
        }
    }

    public static void unblock() {
        if (!BEAMS.isEmpty()) {
            for (int i = 0; i < MOST_IN_THE_WAY; i++) {
                RenderSystem.setShaderTexture(FIRST_UNIT + i, 0);
            }
        }
    }

    public static void draw(final RenderLevelStageEvent event) {
        ShaderInstance paint = BeyondShaders.getRiftPicture();
        ShaderInstance put = BeyondShaders.getRiftPictureDraw();
        if (paint != null && put != null && !BEAMS.isEmpty() && !RiftSurfaces.DRAWN.isEmpty()) {
            draw(event, paint, put);
        }
        BEAMS.clear();
    }

    private static void draw(final RenderLevelStageEvent event, final ShaderInstance paint, final ShaderInstance put) {
        ShaderInstance previousShader = RenderSystem.getShader();
        int[] textures = {RenderSystem.getShaderTexture(0), RenderSystem.getShaderTexture(1), RenderSystem.getShaderTexture(2),
                RenderSystem.getShaderTexture(3)};
        GlStateBackup found = new GlStateBackup();
        RenderSystem.backupGlState(found);
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        try {
            for (RiftSurfaces.Drawn drawn : RiftSurfaces.DRAWN) {
                for (RiftSheet sheet : drawn.surface().sheets()) {
                    if (!sheet.isEmpty() && paint(paint, drawn, sheet)) {
                        main.bindWrite(true);
                        put(put, drawn, sheet, event);
                    }
                }
            }
        } catch (Exception e) {
            RenderFailureLog.error("[rift] projected picture failed", e);
        } finally {
            RenderSystem.restoreGlState(found);
            for (int i = 0; i < textures.length; i++) {
                RenderSystem.setShaderTexture(i, textures[i]);
            }
            unblock();
            RenderSystem.setShader(() -> previousShader);
            main.bindWrite(true);
        }
    }

    private static boolean paint(final ShaderInstance ours, final RiftSurfaces.Drawn drawn, final RiftSheet sheet) {
        RiftPrograms own = drawn.surface().programs();
        ShaderInstance shader = own == null ? ours : own.picture();
        boolean painted = false;
        for (Beam beam : BEAMS) {
            for (Gate gate : beam.gates) {
                Vector3f lens = gate.toLattice.transformPosition(new Vector3f(beam.projector.eyeRel()));
                if (gate.surface != drawn.surface() || lens.z * drawn.eye().z <= 0.0F || beam.projector.be().isRemoved()) {
                    continue;
                }
                if (!painted) {
                    painted = true;
                    startPicture(shader, drawn, sheet);
                }
                shader.safeGetUniform("Lens").set(lens.x, lens.y, lens.z);
                shader.safeGetUniform("ToPicture").set(new Matrix4f(gate.toLattice).invert().mulLocal(beam.projector.vp()));
                RenderSystem.setShaderTexture(2, beam.projector.depthColorTexId());
                block(shader, beam.gates, gate);
                ProjectorDeferredDecal.drawProjectorSlots(shader, beam.projector.be(), false);
            }
        }
        return painted;
    }

    private static void startPicture(final ShaderInstance shader, final RiftSurfaces.Drawn drawn, final RiftSheet sheet) {
        RiftSurfaces.Surface surface = drawn.surface();
        RiftDots dots = sheet.dots();
        TextureTarget picture = RiftSurfaces.canvas(dots);
        picture.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
        picture.clear(Minecraft.ON_OSX);
        RiftSurfaces.bind(picture, dots.columns(), dots.rows());
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.setShader(() -> shader);
        surface.show(shader, drawn.eye(), drawn.seconds());
        sheet.show(shader);
        surface.showInterior(shader);
        shader.safeGetUniform("Throw").set((float) ProjectorRenderer.MAX_THROW);
    }

    private static void put(final ShaderInstance shader, final RiftSurfaces.Drawn drawn, final RiftSheet sheet,
                            final RenderLevelStageEvent event) {
        RiftSurfaces.Surface surface = drawn.surface();
        RiftDots dots = sheet.dots();
        TextureTarget picture = RiftSurfaces.canvas(dots);
        Matrix4f projection = event.getProjectionMatrix();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.setShader(() -> shader);
        shader.safeGetUniform("ToScreen").set(new Matrix4f(projection).mul(event.getModelViewMatrix()));
        // walking, a hit and nausea shake the view inside this matrix, so its depth terms are worked out from the last two rows
        Vector3f away = projection.getRow(3, new Vector3f());
        float scale = projection.getRow(2, new Vector3f()).dot(away) / away.lengthSquared();
        shader.safeGetUniform("Depths").set(-scale, projection.m32() - scale * projection.m33());
        surface.show(shader, drawn.eye(), drawn.seconds());
        sheet.show(shader);
        RenderSystem.setShaderTexture(0, picture.getColorTextureId());
        RenderSystem.setShaderTexture(2, ProjectorDeferredDecal.sceneDepth());
        BufferBuilder out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        surface.mesh().place(drawn.place(), drawn.seconds());
        surface.mesh().sheet(out, sheet.cells(), dots.oneTexelEach(picture.width, picture.height));
        MeshData mesh = out.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }
}
