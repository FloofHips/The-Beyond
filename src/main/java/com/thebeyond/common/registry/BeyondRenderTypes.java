package com.thebeyond.common.registry;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.ClientHooks;

import java.util.function.BiFunction;
import java.util.function.Function;

public class BeyondRenderTypes extends RenderType {
    public BeyondRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean affectsCrumbling, boolean sortOnUpload, Runnable setupState, Runnable clearState) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
    }
    private static final RenderStateShard.ShaderStateShard RENDERTYPE_ENTITY_TRANSLUCENT_UNLIT_SHADER = new RenderStateShard.ShaderStateShard(ClientHooks.ClientEvents::getEntityTranslucentUnlitShader);
    static RenderStateShard.ShaderStateShard DEPTH_SHADER_STATE = new RenderStateShard.ShaderStateShard(BeyondShaders::getRenderTypeDepthOverlay);
    static RenderStateShard.ShaderStateShard REFUGE_GRADIENT_SHADER_STATE = new RenderStateShard.ShaderStateShard(BeyondShaders::getRefugeGradient);

    public static final Function<ResourceLocation, RenderType> REFUGE_GRADIENT = Util.memoize((location) -> {
        CompositeState compositeState = CompositeState.builder()
                .setShaderState(REFUGE_GRADIENT_SHADER_STATE)
                .setTextureState(new TextureStateShard(location, false, false))
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setCullState(NO_CULL)
                .setLightmapState(LIGHTMAP)
                .setOverlayState(OVERLAY)
                .createCompositeState(true);
        return create("refuge_gradient", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true, compositeState);
    });

    public static RenderType getRefugeGradient(ResourceLocation location) {
        return REFUGE_GRADIENT.apply(location);
    }

    public static RenderType unlitTranslucent(ResourceLocation textureLocation) {
        RenderType.CompositeState renderState = CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_UNLIT_SHADER).setTextureState(new RenderStateShard.TextureStateShard(textureLocation, false, false)).setTransparencyState(RenderType.TRANSLUCENT_TRANSPARENCY).setCullState(RenderType.CULL).setLightmapState(RenderType.LIGHTMAP).setOverlayState(RenderType.OVERLAY).createCompositeState(true);
        return RenderType.create("entity_unlit_translucent", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, true, false, renderState);
    }

    public static RenderType getEntityDepth(ResourceLocation location) {
        return ENTITY_DEPTH.apply(location);
    }

    public static final Function<ResourceLocation, RenderType> ENTITY_DEPTH = Util.memoize((location) -> {
        CompositeState compositeState = CompositeState.builder()
                .setShaderState(DEPTH_SHADER_STATE)
                .setTextureState(new TextureStateShard(location, false, false))
                .setTransparencyState(CRUMBLING_TRANSPARENCY)
                .setCullState(CULL)
                .setLightmapState(LIGHTMAP)
                .setOverlayState(OVERLAY)
                .createCompositeState(true);
        return create("entity_depth", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true, compositeState);
    });

    public static final Function<ResourceLocation, RenderType> ENTITY_TRANSLUCENT_CULLED = Util.memoize((location) -> {
        CompositeState compositeState = CompositeState.builder()
                .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                .setTextureState(new TextureStateShard(location, false, false))
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setCullState(CULL)
                .setLightmapState(LIGHTMAP)
                .setOverlayState(OVERLAY)
                .createCompositeState(true);
        return create("entity_translucent_culled", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true, compositeState);
    });

    public static RenderType entityTranslucentCulled(ResourceLocation location) {
        return ENTITY_TRANSLUCENT_CULLED.apply(location);
    }

    public static final Function<ResourceLocation, RenderType> ENTITY_TRANSLUCENT_NO_CULLED = Util.memoize((location) -> {
        CompositeState compositeState = CompositeState.builder()
                .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                .setTextureState(new TextureStateShard(location, false, false))
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setCullState(NO_CULL)
                .setLightmapState(LIGHTMAP)
                .setOverlayState(OVERLAY)
                .createCompositeState(true);
        return create("entity_translucent_no_culled", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true, compositeState);
    });

    public static RenderType entityTranslucentNoCulled(ResourceLocation location) {
        return ENTITY_TRANSLUCENT_NO_CULLED.apply(location);
    }

    // Only without a shader pack, since Iris has no equivalent of the unlit shader.
    public static final Function<ResourceLocation, RenderType> ENTITY_TRANSLUCENT_NO_CULLED_UNLIT = Util.memoize((location) -> {
        CompositeState compositeState = CompositeState.builder()
                .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_UNLIT_SHADER)
                .setTextureState(new TextureStateShard(location, false, false))
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setCullState(NO_CULL)
                .setLightmapState(LIGHTMAP)
                .setOverlayState(OVERLAY)
                .createCompositeState(true);
        return create("entity_translucent_no_culled_unlit", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true, compositeState);
    });

    public static RenderType entityTranslucentNoCulledUnlit(ResourceLocation location) {
        return ENTITY_TRANSLUCENT_NO_CULLED_UNLIT.apply(location);
    }

    public static final Function<ResourceLocation, RenderType> ENTITY_TRANSLUCENT_EMISSIVE_CULLED = Util.memoize((location) -> {
        CompositeState compositeState = CompositeState.builder()
                .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                .setTextureState(new TextureStateShard(location, false, false))
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setCullState(CULL)
                .setWriteMaskState(COLOR_WRITE)
                .setOverlayState(OVERLAY)
                .createCompositeState(true);
        return create("entity_translucent_emissive_culled", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true, compositeState);
    });

    public static RenderType entityTranslucentEmissiveCulled(ResourceLocation location) {
        return ENTITY_TRANSLUCENT_EMISSIVE_CULLED.apply(location);
    }

    public static final Function<ResourceLocation, RenderType> ENTITY_TRANSLUCENT_EMISSIVE_NO_CULLED = Util.memoize((location) -> {
        CompositeState compositeState = CompositeState.builder()
                .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                .setTextureState(new TextureStateShard(location, false, false))
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setCullState(NO_CULL)
                .setWriteMaskState(COLOR_WRITE)
                .setOverlayState(OVERLAY)
                .createCompositeState(true);
        return create("entity_translucent_emissive_no_culled", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true, compositeState);
    });

    public static RenderType entityTranslucentEmissiveNoCulled(ResourceLocation location) {
        return ENTITY_TRANSLUCENT_EMISSIVE_NO_CULLED.apply(location);
    }

    // unsorted, so that the glow of the rift covers its walls and the motes cover both
    public static final BiFunction<ResourceLocation, Boolean, RenderType> RIFT = Util.memoize((location, emissive) -> {
        CompositeState compositeState = CompositeState.builder()
                .setShaderState(emissive ? RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER : RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                .setTextureState(new TextureStateShard(location, false, false))
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setCullState(NO_CULL)
                .setWriteMaskState(COLOR_WRITE)
                .setLightmapState(LIGHTMAP)
                .setOverlayState(OVERLAY)
                .createCompositeState(false);
        return create("rift", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, false, compositeState);
    });

    public static RenderType rift(ResourceLocation location, boolean emissive) {
        return RIFT.apply(location, emissive);
    }

    public static final Function<ResourceLocation, RenderType> RIFT_DEPTH = Util.memoize((location) -> {
        CompositeState compositeState = CompositeState.builder()
                .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                .setTextureState(new TextureStateShard(location, false, false))
                .setCullState(NO_CULL)
                .setWriteMaskState(DEPTH_WRITE)
                .createCompositeState(false);
        return create("rift_depth", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, false, compositeState);
    });

    public static RenderType riftDepth(ResourceLocation location) {
        return RIFT_DEPTH.apply(location);
    }

    static RenderStateShard.ShaderStateShard MIRROR_SHADER_STATE = new RenderStateShard.ShaderStateShard(BeyondShaders::getMirror);
    static RenderStateShard.ShaderStateShard PROJECTOR_DIST_SHADER_STATE = new RenderStateShard.ShaderStateShard(BeyondShaders::getProjectorDist);
    static RenderStateShard.ShaderStateShard PROJECTOR_DIST_PEEL_SHADER_STATE = new RenderStateShard.ShaderStateShard(BeyondShaders::getProjectorDistPeel);
    static RenderStateShard.ShaderStateShard PROJECTOR_DIST_ENTITY_SHADER_STATE = new RenderStateShard.ShaderStateShard(BeyondShaders::getProjectorDistEntity);
    static RenderStateShard.ShaderStateShard PROJECTOR_DIST_BLOCK_ENTITY_SHADER_STATE = new RenderStateShard.ShaderStateShard(BeyondShaders::getProjectorDistBlockEntity);
    static RenderStateShard.ShaderStateShard PROJECTOR_DIST_BLOCK_ENTITY_PEEL_SHADER_STATE = new RenderStateShard.ShaderStateShard(BeyondShaders::getProjectorDistBlockEntityPeel);
    // Veil rebinds its main buffer for any main_target render type while its lights are on, so the capture uses its own output
    private static final OutputStateShard PROJECTOR_CAPTURE_TARGET = new OutputStateShard("the_beyond_projector_capture", () -> {}, () -> {});

    public static final Function<ResourceLocation, RenderType> MIRROR = Util.memoize((location) -> {
        CompositeState compositeState = CompositeState.builder()
                .setShaderState(MIRROR_SHADER_STATE)
                .setTextureState(new TextureStateShard(location, false, false))
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setCullState(NO_CULL)
                .setWriteMaskState(COLOR_WRITE)
                .setLayeringState(POLYGON_OFFSET_LAYERING)
                .createCompositeState(false);
        return create("mirror", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, false, compositeState);
    });

    public static RenderType mirror(ResourceLocation location) {
        return MIRROR.apply(location);
    }

    public static final Function<ResourceLocation, RenderType> MIRROR_PACK = Util.memoize((location) -> {
        CompositeState compositeState = CompositeState.builder()
                .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                .setTextureState(new TextureStateShard(location, false, false))
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setCullState(NO_CULL)
                .setWriteMaskState(COLOR_WRITE)
                .setLightmapState(LIGHTMAP)
                .setOverlayState(OVERLAY)
                .createCompositeState(true);
        return create("mirror_pack", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true, compositeState);
    });

    public static RenderType mirrorPack(ResourceLocation location) {
        return MIRROR_PACK.apply(location);
    }

    public static final Function<ResourceLocation, RenderType> PROJECTOR_PACK = Util.memoize((location) -> {
        CompositeState compositeState = CompositeState.builder()
                .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                .setTextureState(new TextureStateShard(location, false, false))
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setCullState(NO_CULL)
                .setWriteMaskState(COLOR_WRITE)
                .setLightmapState(LIGHTMAP)
                .setOverlayState(OVERLAY)
                .createCompositeState(true);
        return create("projector_pack", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true, compositeState);
    });

    public static RenderType projectorPack(ResourceLocation location) {
        return PROJECTOR_PACK.apply(location);
    }

    // the reflection turns the faces around, so culling would hide the wrong ones
    public static final RenderType MIRROR_OCCLUDER = create(
            "mirror_occluder",
            DefaultVertexFormat.POSITION,
            VertexFormat.Mode.QUADS,
            1536,
            false,
            false,
            CompositeState.builder()
                    .setShaderState(POSITION_SHADER)
                    .setWriteMaskState(DEPTH_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    public static final RenderType PROJECTOR_DEPTH_BLOCK = create(
            "projector_depth_block",
            DefaultVertexFormat.POSITION_TEX,
            VertexFormat.Mode.QUADS,
            1536,
            false,
            false,
            CompositeState.builder()
                    .setShaderState(PROJECTOR_DIST_SHADER_STATE)
                    .setOutputState(PROJECTOR_CAPTURE_TARGET)
                    .setTextureState(new TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, false))
                    .setWriteMaskState(COLOR_DEPTH_WRITE)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    public static final RenderType PROJECTOR_DEPTH_BLOCK_PEEL = create(
            "projector_depth_block_peel",
            DefaultVertexFormat.POSITION_TEX,
            VertexFormat.Mode.QUADS,
            1536,
            false,
            false,
            CompositeState.builder()
                    .setShaderState(PROJECTOR_DIST_PEEL_SHADER_STATE)
                    .setOutputState(PROJECTOR_CAPTURE_TARGET)
                    .setTextureState(new TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, false))
                    .setWriteMaskState(COLOR_DEPTH_WRITE)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    // Leaves blue alone, so the distance to the blocks survives under an entity and can clip its shadow.
    private static final WriteMaskStateShard COLOR_NO_B_DEPTH_WRITE = new WriteMaskStateShard(true, true) {
        @Override
        public void setupRenderState() {
            com.mojang.blaze3d.systems.RenderSystem.depthMask(true);
            com.mojang.blaze3d.systems.RenderSystem.colorMask(true, true, false, true);
        }

        @Override
        public void clearRenderState() {
            com.mojang.blaze3d.systems.RenderSystem.colorMask(true, true, true, true);
        }
    };

    public static final Function<ResourceLocation, RenderType> PROJECTOR_DEPTH_ENTITY = Util.memoize((location) -> {
        CompositeState compositeState = CompositeState.builder()
                .setShaderState(PROJECTOR_DIST_ENTITY_SHADER_STATE)
                .setOutputState(PROJECTOR_CAPTURE_TARGET)
                .setTextureState(new TextureStateShard(location, false, false))
                .setWriteMaskState(COLOR_NO_B_DEPTH_WRITE)
                .setDepthTestState(LEQUAL_DEPTH_TEST)
                .setCullState(NO_CULL)
                .createCompositeState(false);
        return create("projector_depth_entity", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, false, compositeState);
    });

    public static RenderType projectorDepthEntity(ResourceLocation location) {
        return PROJECTOR_DEPTH_ENTITY.apply(location);
    }

    public static final Function<ResourceLocation, RenderType> PROJECTOR_DEPTH_BLOCK_ENTITY = Util.memoize((location) -> {
        CompositeState compositeState = CompositeState.builder()
                .setShaderState(PROJECTOR_DIST_BLOCK_ENTITY_SHADER_STATE)
                .setOutputState(PROJECTOR_CAPTURE_TARGET)
                .setTextureState(new TextureStateShard(location, false, false))
                .setWriteMaskState(COLOR_DEPTH_WRITE)
                .setDepthTestState(LEQUAL_DEPTH_TEST)
                .setCullState(NO_CULL)
                .createCompositeState(false);
        return create("projector_depth_block_entity", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, false, compositeState);
    });

    public static RenderType projectorDepthBlockEntity(ResourceLocation location) {
        return PROJECTOR_DEPTH_BLOCK_ENTITY.apply(location);
    }

    private static final TransparencyStateShard MIN_BLEND = new TransparencyStateShard("the_beyond_min_blend", () -> {
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.blendEquation(org.lwjgl.opengl.GL14.GL_MIN);
    }, () -> {
        com.mojang.blaze3d.systems.RenderSystem.blendEquation(org.lwjgl.opengl.GL14.GL_FUNC_ADD);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    });

    public static final Function<ResourceLocation, RenderType> PROJECTOR_DEPTH_BLOCK_ENTITY_PEEL = Util.memoize((location) -> {
        CompositeState compositeState = CompositeState.builder()
                .setShaderState(PROJECTOR_DIST_BLOCK_ENTITY_PEEL_SHADER_STATE)
                .setOutputState(PROJECTOR_CAPTURE_TARGET)
                .setTextureState(new TextureStateShard(location, false, false))
                .setTransparencyState(MIN_BLEND)
                .setWriteMaskState(COLOR_WRITE)
                .setDepthTestState(NO_DEPTH_TEST)
                .setCullState(NO_CULL)
                .createCompositeState(false);
        return create("projector_depth_block_entity_peel", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, false, compositeState);
    });

    public static RenderType projectorDepthBlockEntityPeel(ResourceLocation location) {
        return PROJECTOR_DEPTH_BLOCK_ENTITY_PEEL.apply(location);
    }

    public static final RenderType MIRROR_OUTLINE = create(
            "mirror_shade",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,
            2048,
            false,
            false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));
}