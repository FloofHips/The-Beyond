package com.thebeyond.client.compat;

import com.thebeyond.TheBeyond;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import team.chisel.ctm.client.model.AbstractCTMBakedModel;
import team.chisel.ctm.client.util.TextureMetadataHandler;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/** Bakes CTM models another mod wrapped after CTM: CTM bakes only the ones it finds unwrapped, and an unbaked one crashes. */
@EventBusSubscriber(modid = TheBeyond.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CtmWrappedModels {
    private static final int MAX_WRAPPERS = 8;

    private CtmWrappedModels() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBakingCompleted(ModelEvent.BakingCompleted event) {
        if (!ModList.get().isLoaded("ctm")) {
            return;
        }
        try {
            Field inner = BakedModelWrapper.class.getDeclaredField("originalModel");
            inner.setAccessible(true);
            Map<ModelResourceLocation, BakedModel> hidden = new HashMap<>();
            Map<String, Integer> wrappers = new TreeMap<>();
            for (Map.Entry<ModelResourceLocation, BakedModel> entry : event.getModels().entrySet()) {
                BakedModel model = entry.getValue();
                int depth = 0;
                while (model instanceof BakedModelWrapper<?> && !(model instanceof AbstractCTMBakedModel)
                        && depth++ < MAX_WRAPPERS) {
                    model = (BakedModel) inner.get(model);
                }
                if (model != entry.getValue() && model instanceof AbstractCTMBakedModel) {
                    hidden.put(entry.getKey(), model);
                    wrappers.merge(entry.getValue().getClass().getName(), 1, Integer::sum);
                }
            }
            if (!hidden.isEmpty()) {
                TextureMetadataHandler.INSTANCE.onModelBake(
                        new ModelEvent.BakingCompleted(event.getModelManager(), hidden, event.getModelBakery()));
                TheBeyond.LOGGER.info("[TheBeyond] Baked {} CTM models that other mods wrapped after CTM: {}",
                        hidden.size(), wrappers);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            TheBeyond.LOGGER.warn("[TheBeyond] Could not bake CTM models wrapped by other mods, "
                    + "their blocks may crash when drawn", e);
        }
    }
}
