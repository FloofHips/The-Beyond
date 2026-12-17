package com.thebeyond.common.event;

import com.thebeyond.TheBeyond;
import com.thebeyond.api.event.BeyondServerLifecycleEvent;
import com.thebeyond.api.worldgen.BeyondTerrainState;
import com.thebeyond.common.item.AnchorLeggingsItem;
import com.thebeyond.common.registry.BeyondTags;
import com.thebeyond.common.worldgen.AuroraciteFloor;
import com.thebeyond.common.worldgen.BeyondEndBiomeSource;
import com.thebeyond.common.worldgen.BeyondEndChunkGenerator;
import com.thebeyond.common.worldgen.BeyondTerrainParams;
import com.thebeyond.common.worldgen.BiomeCellScale;
import com.thebeyond.common.worldgen.features.AuroraciteLayerDTFeature;
import com.thebeyond.common.worldgen.features.AuroraciteLayerFeature;
import com.thebeyond.internal.worldgen.BeyondTerrainStateInternal;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.dimension.LevelStem;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** Beyond's static state lifecycle: recompute at HIGHEST, the API event at LOWEST so subscribers see settled state. */
@EventBusSubscriber(modid = TheBeyond.MODID)
public final class BeyondCoreLifecycle {
    private BeyondCoreLifecycle() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void recomputeState(ServerAboutToStartEvent event) {
        // reset first, CreateWorldScreen may have left the flag stale, the LEVEL_STEM registry decides
        BeyondTerrainStateInternal.reset();
        Registry<LevelStem> levelStems = event.getServer().registryAccess()
                .registryOrThrow(Registries.LEVEL_STEM);
        LevelStem endStem = levelStems.get(LevelStem.END);
        if (endStem != null && endStem.generator().getBiomeSource() instanceof BeyondEndBiomeSource) {
            BeyondTerrainStateInternal.markActive();
            BiomeCellScale.resolve(event.getServer());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fireAboutToStart(ServerAboutToStartEvent event) {
        clearSeedCaches();
        // Addons mark structures and add biomes in this event, so it runs inside the warm-up and before the disabled-biomes tag.
        com.thebeyond.api.worldgen.BeyondForeignStructureProfiles.warming(true);
        try {
            NeoForge.EVENT_BUS.post(new BeyondServerLifecycleEvent.AboutToStart(
                    event.getServer(), BeyondTerrainState.isActive()));
            applyDisabledBiomesTag(event.getServer());
            com.thebeyond.common.worldgen.AutoHostWarmUp.run(event.getServer());
        } finally {
            com.thebeyond.api.worldgen.BeyondForeignStructureProfiles.warming(false);
        }
    }

    private static void applyDisabledBiomesTag(MinecraftServer server) {
        LevelStem endStem = server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).get(LevelStem.END);
        if (endStem == null) return;
        BeyondEndBiomeSource.disableTagged(endStem.generator().getBiomeSource(),
                server.registryAccess().registryOrThrow(Registries.BIOME).getTag(BeyondTags.DISABLED_BIOMES));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void fireStopped(ServerStoppedEvent event) {
        // Fire while Beyond state is still live so subscribers can read it during teardown.
        NeoForge.EVENT_BUS.post(new BeyondServerLifecycleEvent.Stopped(
                event.getServer(), BeyondTerrainState.isActive()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void resetCoreState(ServerStoppedEvent event) {
        BeyondTerrainStateInternal.reset();
        BeyondEndChunkGenerator.activeTerrainParams = BeyondTerrainParams.DEFAULTS;
        clearSeedCaches();
        BiomeCellScale.reset();
        com.thebeyond.common.worldgen.BeyondGenDiagnostics.reset();
        com.thebeyond.common.worldgen.AutoHostWarmUp.reset();
        com.thebeyond.common.worldgen.StructureShape.reset();
        com.thebeyond.common.worldgen.StructureReadings.reset();
        AuroraciteLayerFeature.resetNoise();
        AuroraciteLayerDTFeature.reset();
        AuroraciteFloor.reset();
        AnchorLeggingsItem.clearCreativeTracking();
        com.thebeyond.common.village.EnadrakeVillages.clearCache();
    }

    private static void clearSeedCaches() {
        BeyondEndChunkGenerator.resetNoises();
        com.thebeyond.api.worldgen.BeyondForeignStructureProfiles.clearLayerDistributed();
        com.thebeyond.api.compat.PancakeScan.clearCache();
    }
}
