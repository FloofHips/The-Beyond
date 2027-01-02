package com.thebeyond.client.renderer.blockentities;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.thebeyond.client.compat.ShaderCompatLib;
import com.thebeyond.client.renderer.RiftProjection;
import com.thebeyond.common.block.blockentities.ProjectorBlockEntity;
import net.minecraft.resources.ResourceLocation;
import com.thebeyond.common.data.ProjectorTexture;
import com.thebeyond.common.registry.BeyondShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.neoforge.client.GlStateBackup;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.util.List;

/** Painted at the end of the level over whatever wrote depth, so liquids and particles catch the picture as a wall does. */
public final class ProjectorDeferredDecal {
    private static final float BIAS = 0.0015f;
    private static final float TEXEL = 1.0f / ProjectorDepthMap.BASE_RES;

    private static TextureTarget sceneDepthCopy;
    private static boolean fabulousSnapshot;

    private ProjectorDeferredDecal() {
    }

    /** The translucent layer starts as a copy of main's depth, so it already holds the opaque blocks and the entities. */
    public static void snapshotFabulousDepth(LevelRenderer lr) {
        RenderTarget translucent = lr.getTranslucentTarget();
        if (translucent == null || ProjectorBlockEntity.LOADED.isEmpty() || !ProjectorRenderer.deferredAvailable()) {
            return;
        }
        ensureSceneDepth(translucent, translucent.width, translucent.height);
        sceneDepthCopy.copyDepthFrom(translucent);
        fabulousSnapshot = true;
        ShaderInstance merge = BeyondShaders.getProjectorDepthMerge();
        if (merge == null) {
            return;
        }
        ShaderInstance prevShader = RenderSystem.getShader();
        GlStateBackup found = new GlStateBackup();
        RenderSystem.backupGlState(found);
        sceneDepthCopy.bindWrite(true);
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LESS);
        RenderSystem.depthMask(true);
        RenderSystem.setShader(() -> merge);
        try {
            merge.safeGetUniform("ScreenSize").set((float) sceneDepthCopy.width, (float) sceneDepthCopy.height);
            for (RenderTarget layer : new RenderTarget[] {lr.getItemEntityTarget(), lr.getParticlesTarget(),
                    lr.getCloudsTarget(), lr.getWeatherTarget()}) {
                if (layer != null && layer.width == sceneDepthCopy.width && layer.height == sceneDepthCopy.height) {
                    RenderSystem.setShaderTexture(0, layer.getDepthTextureId());
                    drawFullscreen();
                }
            }
        } finally {
            RenderSystem.setShaderTexture(0, 0);
            RenderSystem.restoreGlState(found);
            RenderSystem.setShader(() -> prevShader);
            Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
        }
    }

    public static void draw(Matrix4f projIn, Matrix4f viewIn, boolean postFinal) {
        boolean snapshot = fabulousSnapshot;
        fabulousSnapshot = false;
        if (ShaderCompatLib.isShadowPass()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        ShaderInstance shader = BeyondShaders.getProjectorDecal();
        if (shader == null) {
            return;
        }
        List<ProjectorDepthMap.Active> active = ProjectorDepthMap.activeThisFrame();
        if (active.isEmpty()) {
            return;
        }

        RenderTarget main = mc.getMainRenderTarget();
        int w = main.width;
        int h = main.height;
        if (w <= 0 || h <= 0) {
            return;
        }

        if (!snapshot || sceneDepthCopy.width != w || sceneDepthCopy.height != h) {
            ensureSceneDepth(main, w, h);
            sceneDepthCopy.copyDepthFrom(main);
        }
        main.bindWrite(true);

        Matrix4f invVP = new Matrix4f(projIn).mul(viewIn).invert();

        ShaderInstance prevShader = RenderSystem.getShader();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.setShader(() -> shader);

        try {
            shader.safeGetUniform("DebugMode").set(!mc.getDebugOverlay().showDebugScreen() ? 0.0f
                    : (mc.player != null && mc.player.isShiftKeyDown() ? 2.0f
                    : (mc.options.keySprint.isDown() ? 3.0f : 1.0f)));
            for (ProjectorDepthMap.Active a : active) {
                ProjectorBlockEntity be = a.be();
                if (be.isRemoved() || be.getLevel() != mc.level) {
                    continue;
                }
                shader.safeGetUniform("InverseViewProj").set(invVP);
                shader.safeGetUniform("ProjectorViewProj").set(a.vp());
                Vector3f e = a.eyeRel();
                shader.safeGetUniform("ProjectorEye").set(e.x, e.y, e.z);
                shader.safeGetUniform("ScreenSize").set((float) w, (float) h);
                shader.safeGetUniform("ConeParams").set(a.coneK(), (float) ProjectorRenderer.MAX_THROW, BIAS, TEXEL);
                RenderSystem.setShaderTexture(1, sceneDepthCopy.getDepthTextureId());
                RenderSystem.setShaderTexture(2, a.depthColorTexId());
                RenderSystem.setShaderTexture(3, a.depthFarTexId());
                RiftProjection.block(shader, a);

                drawProjectorSlots(shader, be, postFinal);
            }
        } finally {
            // units 1 and 2 are the overlay and lightmap in vanilla entity shaders, so clear them
            RenderSystem.setShaderTexture(1, 0);
            RenderSystem.setShaderTexture(2, 0);
            RenderSystem.setShaderTexture(3, 0);
            RiftProjection.unblock();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShader(() -> prevShader);
        }
    }

    public static int sceneDepth() {
        return sceneDepthCopy.getDepthTextureId();
    }

    public static void drawProjectorSlots(ShaderInstance shader, ProjectorBlockEntity be, boolean postFinal) {
        int mode = be.getMode();
        ResourceLocation gradeId = ProjectorRenderer.frontGlassGradeId(be);
        for (ProjectorSlides.Slide slide : ProjectorSlides.of(be)) {
            ProjectorRenderer.Resolved base = ProjectorRenderer.resolveTexture(slide.stack(), gradeId);
            if (base == null) {
                continue;
            }
            ProjectorTexture.Region region = ProjectorRenderer.regionFor(mode, slide.index(), slide.count(), base.region());
            shader.safeGetUniform("ImageRegion").set(region.u0(), region.v0(), region.u1(), region.v1());
            shader.safeGetUniform("Flags").set(base.flipV() ? 1.0f : 0.0f, ProjectorTunables.SHADOW_STRENGTH, base.opacity() * slide.opacity(),
                    postFinal ? ProjectorTunables.NEAR_CUTOFF : 0.0f);
            RenderSystem.setShaderTexture(0, base.texture());
            drawFullscreen();
        }
    }

    public static void drawFullscreen() {
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        bb.addVertex(-1.0f, -1.0f, 0.0f);
        bb.addVertex(1.0f, -1.0f, 0.0f);
        bb.addVertex(1.0f, 1.0f, 0.0f);
        bb.addVertex(-1.0f, 1.0f, 0.0f);
        BufferUploader.drawWithShader(bb.buildOrThrow());
    }

    private static void ensureSceneDepth(RenderTarget src, int w, int h) {
        // a depth blit needs matching formats, and stencil can't be turned off on a target
        if (sceneDepthCopy != null && sceneDepthCopy.isStencilEnabled() && !src.isStencilEnabled()) {
            sceneDepthCopy.destroyBuffers();
            sceneDepthCopy = null;
        }
        if (sceneDepthCopy == null) {
            sceneDepthCopy = new TextureTarget(w, h, true, Minecraft.ON_OSX);
            sceneDepthCopy.setFilterMode(GL11.GL_NEAREST);
        } else if (sceneDepthCopy.width != w || sceneDepthCopy.height != h) {
            sceneDepthCopy.resize(w, h, Minecraft.ON_OSX);
            sceneDepthCopy.setFilterMode(GL11.GL_NEAREST);
        }
        if (src.isStencilEnabled() && !sceneDepthCopy.isStencilEnabled()) {
            sceneDepthCopy.enableStencil();
        }
    }
}
