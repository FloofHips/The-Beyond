package com.thebeyond.client.renderer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.thebeyond.client.compat.ShaderCompatLib;
import com.thebeyond.client.compat.VeilCompat;
import com.thebeyond.client.renderer.util.RiftMesh;
import com.thebeyond.common.entity.RiftEntity;
import com.thebeyond.common.entity.util.rift.RiftShape;
import com.thebeyond.common.registry.BeyondRenderTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.GlStateBackup;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

public class RiftRenderer extends EntityRenderer<RiftEntity> {

    public RiftRenderer(final EntityRendererProvider.Context context) {
        super(context);
    }

    @Nullable
    @Override
    public ResourceLocation getTextureLocation(final RiftEntity rift) {
        return null; // with a texture the projector would cast the sheet as a solid shadow
    }

    @Override
    public void render(final RiftEntity rift, final float yaw, final float partialTick, final PoseStack pose,
                       final MultiBufferSource buffers, final int packedLight) {
        super.render(rift, yaw, partialTick, pose, buffers, packedLight);
        RiftSurfaces.Surface surface = RiftSurfaces.get(rift);
        if (surface == null || surface.opening() == 0 || ShaderCompatLib.isShadowPass()) {
            return;
        }
        boolean seenDirectly = RiftSurfaces.isPaintedView(RenderSystem.getModelViewMatrix());
        List<RiftSheet> sheets = seenDirectly || surface.mirrored().isEmpty() ? surface.sheets() : List.of(surface.mirrored());
        RiftShape shape = rift.getShape();
        float distance = pose.last().pose().getTranslation(new Vector3f()).length();
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-rift.getYRot()));
        pose.translate(-0.5F * shape.width() / RiftShape.CELLS_PER_BLOCK, (float) -shape.floor() / RiftShape.CELLS_PER_BLOCK, 0.0F);

        Matrix4f place = new Matrix4f(pose.last().pose());
        pose.popPose();
        float seconds = RiftSurfaces.clock(rift, partialTick);
        RiftMesh mesh = surface.mesh();
        mesh.place(place, seconds);
        Vector3f eye = eyeFrom(place);
        drawSolid(buffers, texture -> RenderType.entityCutoutNoCull(texture, false), surface, sheets, eye);
        boolean pack = ShaderCompatLib.isShaderPackActive();
        if (pack) {
            // covers the colours that the pack has just shaded, while the first pass stays for its depth
            drawSolid(buffers, texture -> BeyondRenderTypes.rift(texture, true), surface, sheets, eye);
        }
        RenderType light = BeyondRenderTypes.rift(surface.frameTexture(), pack);
        RiftSurfaces.Drawn drawn = new RiftSurfaces.Drawn(surface, light, place, eye, seconds, distance);
        if (seenDirectly) {
            RiftSurfaces.DRAWN.add(drawn);
            return;
        }
        if (buffers instanceof MultiBufferSource.BufferSource waiting) {
            waiting.endBatch();
        }
        addLight(drawn, buffers.getBuffer(light));
    }

    private static Vector3f eyeFrom(final Matrix4f place) {
        return new Matrix4f(RenderSystem.getModelViewMatrix()).mul(place).invert().getTranslation(new Vector3f());
    }

    private static void drawSolid(final MultiBufferSource buffers, final Function<ResourceLocation, RenderType> type,
                                  final RiftSurfaces.Surface surface, final List<RiftSheet> sheets, final Vector3f eye) {
        for (RiftSheet sheet : sheets) {
            if (!sheet.isEmpty()) {
                surface.mesh().sheet(buffers.getBuffer(type.apply(sheet.texture())), sheet.cells(), sheet.layout());
            }
        }
        surface.mesh().walls(buffers.getBuffer(type.apply(surface.frameTexture())), surface.opening(), eye,
                RiftSurfaces.wallDepth(eye.z), true);
    }

    public static void drawLights() {
        if (RiftSurfaces.DRAWN.isEmpty()) {
            return;
        }
        GlStateBackup found = new GlStateBackup();
        RenderSystem.backupGlState(found);
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        for (RiftSurfaces.Drawn drawn : farthestFirst()) {
            addLight(drawn, buffers.getBuffer(drawn.light()));
            // one by one, since Iris would draw what it has collected in the opposite order
            buffers.endBatch();
        }
        RenderSystem.restoreGlState(found);
    }

    public static void drawLayeredLights(final LevelRenderer level) {
        RenderTarget layer = level.getParticlesTarget();
        if (layer == null || RiftSurfaces.DRAWN.isEmpty()) {
            return;
        }
        RiftShards.keepParticles(layer);
        boolean suspended = VeilCompat.suspendBuffers();
        GlStateBackup found = new GlStateBackup();
        RenderSystem.backupGlState(found);
        layer.bindWrite(false);
        for (RiftSurfaces.Drawn drawn : farthestFirst()) {
            drawLight(drawn, drawn.light());
        }
        // Fabulous sorts its layers by depth, so the light writes its own, and Flywheel has turned the mask off by now
        RenderSystem.depthMask(true);
        for (RiftSurfaces.Drawn drawn : RiftSurfaces.DRAWN) {
            drawLight(drawn, BeyondRenderTypes.riftDepth(drawn.surface().frameTexture()));
        }
        RenderSystem.restoreGlState(found);
        VeilCompat.resumeBuffers(suspended);
        Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
    }

    private static List<RiftSurfaces.Drawn> farthestFirst() {
        RiftSurfaces.DRAWN.sort(Comparator.comparingDouble(drawn -> -drawn.distance()));
        return RiftSurfaces.DRAWN;
    }

    private static void drawLight(final RiftSurfaces.Drawn drawn, final RenderType type) {
        BufferBuilder out = Tesselator.getInstance().begin(type.mode(), type.format());
        addLight(drawn, out);
        MeshData light = out.build();
        if (light != null) {
            type.draw(light);
        }
    }

    private static void addLight(final RiftSurfaces.Drawn drawn, final VertexConsumer out) {
        RiftMesh mesh = drawn.surface().mesh();
        int opening = drawn.surface().opening();
        Matrix4f view = RenderSystem.getModelViewMatrix();
        mesh.walls(out, opening, drawn.eye(), RiftSurfaces.wallDepth(drawn.eye().z), false);
        mesh.glow(out, opening);
        drawn.surface().debris().motes(drawn.seconds(), opening, (x, y, z, size) -> mesh.mote(drawn.place(), view, out, x, y, z, size));
    }
}
