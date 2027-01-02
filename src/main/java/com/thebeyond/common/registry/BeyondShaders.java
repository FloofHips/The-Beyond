package com.thebeyond.common.registry;

import net.minecraft.client.renderer.ShaderInstance;

import javax.annotation.Nullable;

public class BeyondShaders {
    private static ShaderInstance ENTITY_DEPTH_SHADER;
    private static ShaderInstance REFUGE_GRADIENT_SHADER;
    private static ShaderInstance MIRROR_SHADER;
    private static ShaderInstance PROJECTOR_GRADE_DATA_SHADER;
    private static ShaderInstance PROJECTOR_DIST_SHADER;
    private static ShaderInstance PROJECTOR_DIST_PEEL_SHADER;
    private static ShaderInstance PROJECTOR_DIST_ENTITY_SHADER;
    private static ShaderInstance PROJECTOR_DIST_BLOCK_ENTITY_SHADER;
    private static ShaderInstance PROJECTOR_DIST_BLOCK_ENTITY_PEEL_SHADER;
    private static ShaderInstance PROJECTOR_DECAL_SHADER;
    @Nullable
    private static ShaderInstance PROJECTOR_DEPTH_MERGE_SHADER;
    @Nullable
    private static ShaderInstance RIFT_FRAME_SHADER;
    @Nullable
    private static ShaderInstance RIFT_PLACE_SHADER;
    @Nullable
    private static ShaderInstance RIFT_SHEET_SHADER;
    @Nullable
    private static ShaderInstance RIFT_SHARD_SHADER;
    @Nullable
    private static ShaderInstance RIFT_PICTURE_SHADER;
    @Nullable
    private static ShaderInstance RIFT_PICTURE_DRAW_SHADER;

    @Nullable
    public static ShaderInstance getRiftFrame() {
        return RIFT_FRAME_SHADER;
    }

    public static void setRiftFrame(ShaderInstance instance) {
        RIFT_FRAME_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getRiftPlace() {
        return RIFT_PLACE_SHADER;
    }

    public static void setRiftPlace(ShaderInstance instance) {
        RIFT_PLACE_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getRiftSheet() {
        return RIFT_SHEET_SHADER;
    }

    public static void setRiftSheet(ShaderInstance instance) {
        RIFT_SHEET_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getRiftShard() {
        return RIFT_SHARD_SHADER;
    }

    public static void setRiftShard(ShaderInstance instance) {
        RIFT_SHARD_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getRiftPicture() {
        return RIFT_PICTURE_SHADER;
    }

    public static void setRiftPicture(ShaderInstance instance) {
        RIFT_PICTURE_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getRiftPictureDraw() {
        return RIFT_PICTURE_DRAW_SHADER;
    }

    public static void setRiftPictureDraw(ShaderInstance instance) {
        RIFT_PICTURE_DRAW_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getRenderTypeDepthOverlay() {
        return ENTITY_DEPTH_SHADER;
    }

    public static void setRenderTypeDepthOverlay(ShaderInstance instance) {
        ENTITY_DEPTH_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getRefugeGradient() {
        return REFUGE_GRADIENT_SHADER;
    }

    public static void setRefugeGradient(ShaderInstance instance) {
        REFUGE_GRADIENT_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getMirror() {
        return MIRROR_SHADER;
    }

    public static void setMirror(ShaderInstance instance) {
        MIRROR_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getProjectorGradeData() {
        return PROJECTOR_GRADE_DATA_SHADER;
    }

    public static void setProjectorGradeData(ShaderInstance instance) {
        PROJECTOR_GRADE_DATA_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getProjectorDist() {
        return PROJECTOR_DIST_SHADER;
    }

    public static void setProjectorDist(ShaderInstance instance) {
        PROJECTOR_DIST_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getProjectorDistPeel() {
        return PROJECTOR_DIST_PEEL_SHADER;
    }

    public static void setProjectorDistPeel(ShaderInstance instance) {
        PROJECTOR_DIST_PEEL_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getProjectorDistEntity() {
        return PROJECTOR_DIST_ENTITY_SHADER;
    }

    public static void setProjectorDistEntity(ShaderInstance instance) {
        PROJECTOR_DIST_ENTITY_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getProjectorDistBlockEntity() {
        return PROJECTOR_DIST_BLOCK_ENTITY_SHADER;
    }

    public static void setProjectorDistBlockEntity(ShaderInstance instance) {
        PROJECTOR_DIST_BLOCK_ENTITY_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getProjectorDistBlockEntityPeel() {
        return PROJECTOR_DIST_BLOCK_ENTITY_PEEL_SHADER;
    }

    public static void setProjectorDistBlockEntityPeel(ShaderInstance instance) {
        PROJECTOR_DIST_BLOCK_ENTITY_PEEL_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getProjectorDecal() {
        return PROJECTOR_DECAL_SHADER;
    }

    public static void setProjectorDecal(ShaderInstance instance) {
        PROJECTOR_DECAL_SHADER = instance;
    }

    @Nullable
    public static ShaderInstance getProjectorDepthMerge() {
        return PROJECTOR_DEPTH_MERGE_SHADER;
    }

    public static void setProjectorDepthMerge(ShaderInstance instance) {
        PROJECTOR_DEPTH_MERGE_SHADER = instance;
    }
}
