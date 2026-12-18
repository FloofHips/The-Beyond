package com.thebeyond.client.compat;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.config.EDhApiVerticalQuality;
import com.seibel.distanthorizons.api.interfaces.config.IDhApiConfig;
import com.seibel.distanthorizons.api.interfaces.config.IDhApiConfigValue;
import com.seibel.distanthorizons.api.interfaces.config.client.IDhApiGraphicsConfig;
import com.thebeyond.BeyondConfig;
import com.thebeyond.TheBeyond;
import com.thebeyond.client.renderer.RenderFailureLog;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

public final class DistantHorizonsCompat {
    private static final boolean LOADED = ModList.get().isLoaded("distanthorizons");
    private static final boolean TRACE = Boolean.getBoolean("thebeyond.traceDistantHorizons");
    private static boolean settingsUnreadable;
    private static boolean qualityUnusable;
    private static boolean qualityWanted;
    private static boolean qualityRaised;
    private static boolean qualityLogged;
    private static boolean resolved;
    private static boolean usable;
    private static Method pipelineManager;
    private static Method pipeline;
    private static Method dhCompat;
    private static Method instance;
    private static Field storedDepthTex;

    private DistantHorizonsCompat() {
    }

    /** Distant Horizons clears the vanilla fog to show far terrain, so a fog of ours would only hide the real chunks in front. */
    public static boolean clearsFog() {
        if (!LOADED || settingsUnreadable) {
            return false;
        }
        try {
            return Settings.clearFog();
        } catch (LinkageError e) {
            settingsUnreadable = true;
            RenderFailureLog.error("[fog] Distant Horizons settings could not be read, the End fog will hide real chunks in front of its far terrain", e);
            return false;
        }
    }

    private static final class Settings {
        static boolean clearFog() {
            IDhApiConfig configs = DhApi.Delayed.configs;
            if (configs == null) {
                return false;
            }
            IDhApiGraphicsConfig graphics = configs.graphics();
            return graphics.renderingEnabled().getValue() && !graphics.fog().enableVanillaFog().getValue();
        }
    }

    /** At Medium, Distant Horizons joins far End islands to the floor with thin pillars, so High is lent while in the End. */
    public static void followDimension(@Nullable Level level) {
        if (!LOADED || qualityUnusable) {
            return;
        }
        boolean want = level != null && level.dimension() == Level.END && BeyondConfig.RAISE_DH_VERTICAL_QUALITY.get();
        if (want == qualityWanted) {
            return;
        }
        try {
            if (want) {
                Boolean raised = Quality.raise();
                if (raised == null) {
                    return;
                }
                qualityRaised = raised;
            } else if (qualityRaised) {
                Quality.restore();
                qualityRaised = false;
            }
            qualityWanted = want;
            if (TRACE) {
                TheBeyond.LOGGER.info("[dh] vertical quality {}", want ? (qualityRaised ? "raised to High" : "left as is") : "given back");
            }
        } catch (LinkageError e) {
            qualityUnusable = true;
            RenderFailureLog.error("[dh] Distant Horizons vertical quality could not be set, far End islands may show thin pillars", e);
        }
    }

    private static final class Quality {
        /** Null while Distant Horizons is still starting. Only Medium is raised, and never over a value another mod set. */
        static Boolean raise() {
            IDhApiConfig configs = DhApi.Delayed.configs;
            if (configs == null) {
                return null;
            }
            IDhApiConfigValue<EDhApiVerticalQuality> quality = configs.graphics().verticalQuality();
            if (quality.getApiValue() != null || quality.getTrueValue() != EDhApiVerticalQuality.MEDIUM || !setHigh(quality)) {
                return false;
            }
            if (!qualityLogged) {
                qualityLogged = true;
                TheBeyond.LOGGER.info("Distant Horizons vertical quality is High while in the End, its menu shows API LOCK there "
                        + "(client config raiseDistantHorizonsVerticalQuality)");
            }
            return true;
        }

        static void restore() {
            IDhApiConfig configs = DhApi.Delayed.configs;
            if (configs != null && configs.graphics().verticalQuality().getApiValue() == EDhApiVerticalQuality.HIGH) {
                configs.graphics().verticalQuality().clearValue();
            }
        }

        @SuppressWarnings("deprecation")
        private static boolean setHigh(IDhApiConfigValue<EDhApiVerticalQuality> quality) {
            try {
                return quality.setValue(EDhApiVerticalQuality.HIGH, "The Beyond");
            } catch (NoSuchMethodError e) {
                // Distant Horizons 3.0 only has the setter without a caller name
                return quality.setValue(EDhApiVerticalQuality.HIGH);
            }
        }
    }

    /** A main target swap makes Iris give Distant Horizons the screen depth, which then draws its LODs over near terrain. */
    public static void relinkIrisDepth() {
        if (!usable()) {
            return;
        }
        try {
            Object current = pipeline.invoke(pipelineManager.invoke(null));
            Object compat = current == null ? null : dhCompat.invoke(current);
            Object internal = compat == null ? null : instance.invoke(compat);
            if (internal == null) {
                return;
            }
            storedDepthTex.setInt(internal, -1);
        } catch (Throwable t) {
            usable = false;
            RenderFailureLog.error("[camera] Distant Horizons depth could not be re-linked, its LODs may cover near terrain until a shader reload", t);
        }
    }

    private static boolean usable() {
        if (!resolved) {
            resolved = true;
            if (ModList.get().isLoaded("iris") && ModList.get().isLoaded("distanthorizons")) {
                try {
                    pipelineManager = Class.forName("net.irisshaders.iris.Iris").getMethod("getPipelineManager");
                    pipeline = pipelineManager.getReturnType().getMethod("getPipelineNullable");
                    dhCompat = Class.forName("net.irisshaders.iris.pipeline.WorldRenderingPipeline").getMethod("getDHCompat");
                    instance = Class.forName("net.irisshaders.iris.compat.dh.DHCompat").getMethod("getInstance");
                    storedDepthTex = Class.forName("net.irisshaders.iris.compat.dh.DHCompatInternal").getDeclaredField("storedDepthTex");
                    storedDepthTex.setAccessible(true);
                    usable = true;
                } catch (Throwable t) {
                    RenderFailureLog.error("[camera] Iris internals for Distant Horizons not found, photos may leave its LODs over near terrain", t);
                }
            }
        }
        return usable;
    }
}
