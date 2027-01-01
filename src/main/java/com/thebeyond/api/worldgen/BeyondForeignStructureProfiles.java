package com.thebeyond.api.worldgen;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Explicit registrations decide how a foreign structure is integrated, and the automatic policy covers the rest. */
@ApiStatus.Experimental
public final class BeyondForeignStructureProfiles {

    private static final Map<ResourceLocation, StructureIntegrationProfile> PROFILES = new ConcurrentHashMap<>();

    private static final Set<ResourceLocation> AUTO_REANCHORED = ConcurrentHashMap.newKeySet();

    private static final Set<ResourceLocation> SUPPRESS_AUTO = ConcurrentHashMap.newKeySet();

    private static final Set<ResourceLocation> SUPPRESS_DIRT_COVER = ConcurrentHashMap.newKeySet();

    // a crashed ship gets only its inside cleared, with no ground built under it
    private static final Set<ResourceLocation> EMBEDDED = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> BASE_PEDESTAL = ConcurrentHashMap.newKeySet();

    private static final Set<ResourceLocation> AUTO_PROJECTED = ConcurrentHashMap.newKeySet();

    private static final Set<String> LAYER_DISTRIBUTED = ConcurrentHashMap.newKeySet();

    private static final Set<String> SESSION_STARTS = ConcurrentHashMap.newKeySet();

    private static volatile boolean warming;

    private static final StructureIntegrationProfile AUTO_SEATED =
            StructureIntegrationProfile.builder(StructureIntegrationProfile.Anchor.SEATED).coverGroundDirt(true).build();

    private static final StructureIntegrationProfile AUTO_SEATED_PROJECTED =
            StructureIntegrationProfile.builder(StructureIntegrationProfile.Anchor.SEATED)
                    .coverGroundDirt(true).rejectUnfit(false).build();

    private static final StructureIntegrationProfile AUTO_FLOAT_CARVED =
            StructureIntegrationProfile.builder(StructureIntegrationProfile.Anchor.FLOATING)
                    .rejectUnfit(false).build();
    private static final Set<ResourceLocation> AUTO_FLOATERS = ConcurrentHashMap.newKeySet();

    public static boolean isAutoFloatCarved(@Nullable ResourceLocation structureId) {
        return structureId != null && AUTO_FLOATERS.contains(structureId);
    }

    public static void markAutoFloatCarved(@Nullable ResourceLocation structureId) {
        if (structureId == null) return;
        if (AUTO_FLOATERS.add(structureId)) noteAutoHost("floaters", structureId);
        EMBEDDED.add(structureId);
    }

    public static void warming(boolean on) {
        warming = on;
    }

    private static void noteAutoHost(String set, ResourceLocation structureId) {
        if (!warming) {
            com.thebeyond.TheBeyond.LOGGER.debug("[Beyond] auto-host {} += {} outside the start-up warm-up", set, structureId);
        }
    }

    public static void markSessionStart(@Nullable ResourceLocation structureId, long startChunkLong) {
        if (structureId != null) SESSION_STARTS.add(structureId + "@" + startChunkLong);
    }

    public static boolean isSessionStart(@Nullable ResourceLocation structureId, long startChunkLong) {
        return structureId != null && SESSION_STARTS.contains(structureId + "@" + startChunkLong);
    }

    private BeyondForeignStructureProfiles() {}

    public static void register(ResourceLocation structureId, StructureIntegrationProfile profile) {
        if (structureId == null || profile == null) return;
        PROFILES.put(structureId, profile);
    }

    @Nullable
    public static StructureIntegrationProfile get(@Nullable ResourceLocation structureId) {
        return structureId == null ? null : PROFILES.get(structureId);
    }

    public static void markAutoReanchored(@Nullable ResourceLocation structureId) {
        if (structureId != null && AUTO_REANCHORED.add(structureId)) noteAutoHost("reanchored", structureId);
    }

    public static void markAutoSeatedProjected(@Nullable ResourceLocation structureId) {
        if (structureId != null && AUTO_PROJECTED.add(structureId)) noteAutoHost("projected", structureId);
    }

    public static void markLayerDistributed(@Nullable ResourceLocation structureId, long startChunkLong) {
        if (structureId != null) LAYER_DISTRIBUTED.add(structureId + "@" + startChunkLong);
    }

    public static boolean isLayerDistributed(@Nullable ResourceLocation structureId, long startChunkLong) {
        return structureId != null && LAYER_DISTRIBUTED.contains(structureId + "@" + startChunkLong);
    }

    public static boolean isAutoSeatedProjected(@Nullable ResourceLocation structureId) {
        return structureId != null && AUTO_PROJECTED.contains(structureId);
    }

    public static void clearLayerDistributed() {
        LAYER_DISTRIBUTED.clear();
        SESSION_STARTS.clear();
    }

    public static void suppressAuto(@Nullable ResourceLocation structureId) {
        if (structureId != null) SUPPRESS_AUTO.add(structureId);
    }

    public static void suppressDirtCover(@Nullable ResourceLocation structureId) {
        if (structureId != null) SUPPRESS_DIRT_COVER.add(structureId);
    }

    public static boolean isDirtCoverSuppressed(@Nullable ResourceLocation structureId) {
        return structureId != null && SUPPRESS_DIRT_COVER.contains(structureId);
    }

    // the island closes on these structures, so only their own volume is cleared and nothing around it
    private static final Set<ResourceLocation> HUG_TERRAIN = ConcurrentHashMap.newKeySet();

    public static void markHugTerrain(@Nullable ResourceLocation structureId) {
        if (structureId != null) HUG_TERRAIN.add(structureId);
    }

    public static boolean isHugTerrain(@Nullable ResourceLocation structureId) {
        return structureId != null && HUG_TERRAIN.contains(structureId);
    }

    public static void markEmbedded(@Nullable ResourceLocation structureId) {
        if (structureId != null) EMBEDDED.add(structureId);
    }

    public static boolean isEmbedded(@Nullable ResourceLocation structureId) {
        return structureId != null && EMBEDDED.contains(structureId);
    }

    public static void markBasePedestal(@Nullable ResourceLocation structureId) {
        // register() would switch off the automatic hosting that gives the structure its carve, so this is only a mark
        if (structureId != null) BASE_PEDESTAL.add(structureId);
    }

    public static boolean isBasePedestal(@Nullable ResourceLocation structureId) {
        return structureId != null && BASE_PEDESTAL.contains(structureId);
    }

    public static boolean isBasePedestal(@Nullable ResourceLocation structureId,
            @Nullable net.minecraft.core.Registry<Structure> registry, @Nullable Structure structure) {
        if (isBasePedestal(structureId)) return true;
        return structure != null && com.thebeyond.common.worldgen.StructureReadings.pedestal(structure, structureId, registry);
    }

    public static boolean pedestalByReading(@Nullable ResourceLocation structureId,
            @Nullable net.minecraft.core.Registry<Structure> registry, @Nullable Structure structure,
            @Nullable StructureIntegrationProfile profile) {
        if (isBasePedestal(structureId) || (profile != null && profile.basePedestal())) return false;
        return isBasePedestal(structureId, registry, structure);
    }

    @Nullable
    public static StructureIntegrationProfile resolve(@Nullable Structure structure, @Nullable ResourceLocation id) {
        if (id == null) return null;
        StructureIntegrationProfile explicit = PROFILES.get(id);
        if (explicit != null) return explicit;
        String ns = id.getNamespace();
        if ("the_beyond".equals(ns) || "minecraft".equals(ns)) return null;
        if (SUPPRESS_AUTO.contains(id)) return null;
        if (AUTO_REANCHORED.contains(id)) return AUTO_SEATED;
        if (AUTO_PROJECTED.contains(id)) return AUTO_SEATED_PROJECTED;
        if (AUTO_FLOATERS.contains(id)) return AUTO_FLOAT_CARVED;
        return null;
    }

    public static boolean isEmpty() { return PROFILES.isEmpty(); }
}
