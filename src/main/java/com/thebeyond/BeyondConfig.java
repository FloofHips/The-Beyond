package com.thebeyond;

import com.thebeyond.common.awareness.AwarenessMode;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.ModConfigSpec;


public class BeyondConfig {
    public static ModConfigSpec COMMON_CONFIG;
    public static ModConfigSpec CLIENT_CONFIG;

    public static ModConfigSpec.BooleanValue ENABLE_CUSTOM_FOG;
    public static ModConfigSpec.BooleanValue CLAMP_WEATHER_LIGHT_MAP;
    public static ModConfigSpec.BooleanValue ENABLE_CUSTOM_SKY;
    public static ModConfigSpec.BooleanValue ENABLE_MAIN_ISLAND_CLOUDS;
    public static ModConfigSpec.BooleanValue RAISE_DH_VERTICAL_QUALITY;
    public static ModConfigSpec.EnumValue<RiftDetail> RIFT_DETAIL;

    public static ModConfigSpec.BooleanValue MIRROR_OCCLUSION_MODEL_BASED;
    public static ModConfigSpec.BooleanValue HIDE_UNDISCOVERED_CONTENT;

    public static ModConfigSpec.EnumValue<AwarenessMode> AWARENESS_MODE;
    public static ModConfigSpec.EnumValue<PrismographResolution> PRISMOGRAPH_RESOLUTION;
    public static ModConfigSpec.IntValue PRISMOGRAPH_POSTERIZATION;
    public static ModConfigSpec.BooleanValue DROP_TOTEM_OF_RESPITE;
    public static ModConfigSpec.IntValue OCARINA_MAX_TRINKETS;
    public static ModConfigSpec.BooleanValue ENADRAKES_RESPECT_MOB_GRIEFING;
    public static ModConfigSpec.IntValue ENADRAKE_REST_MIN_TICKS;
    public static ModConfigSpec.IntValue ENADRAKE_REST_MAX_TICKS;
    public static final int ENADRAKE_REST_LIMIT = 72000;

    public static ModConfigSpec.BooleanValue DEAFENING_DISENGAGE;
    public static ModConfigSpec.IntValue DEAFENING_LOCAL_CAP;
    public static ModConfigSpec.IntValue DEAFENING_GLOBAL_CAP;
    public static ModConfigSpec.IntValue WARDEN_ENRAGE_ANGER;
    public static ModConfigSpec.IntValue WARDEN_SMELL_RADIUS;

    public static ModConfigSpec.IntValue VOID_SEA_OFFSET;
    public static ModConfigSpec.DoubleValue BIOME_WIDTH_MULTIPLIER;
    public static ModConfigSpec.DoubleValue BIOME_HEIGHT_MULTIPLIER;

    public enum PrismographResolution {
        x16(16), x32(32), x64(64), x128(128), x256(256);

        private final int size;
        PrismographResolution(int size) { this.size = size; }
        public int toInt() { return size; }
    }

    public enum RiftDetail { FIXED, FINER_NEARBY }

    static {

        ModConfigSpec.Builder COMMON_BUILDER = new ModConfigSpec.Builder();

        // optional discovery gating that hides content until players find it, off by default, uncomment to enable
        /*
        COMMON_BUILDER.comment("Progression / discovery gating").push("awareness");
        HIDE_UNDISCOVERED_CONTENT = COMMON_BUILDER
                .comment("Hide progression-gated content (biomes, structures, items,",
                        "creative-tab entries, /locate targets, compass suggestions,",
                        "JEI/REI recipes) until the player personally discovers it.",
                        "When false, all content is visible regardless of progression.",
                        "Default: true")
                .translation(TheBeyond.MODID + ".config.hide_undiscovered_content")
                .define("hideUndiscoveredContent", true);
        AWARENESS_MODE = COMMON_BUILDER
                .comment("How awareness is shared between players on the server.",
                        "PER_PLAYER — each player has independent progression.",
                        "SHARED_WORLD — any player's discovery unlocks content for all.",
                        "PER_PLAYER_WITH_IMPORT — per-player, but players may import",
                        "                         awareness from other worlds (on login).",
                        "Default: PER_PLAYER")
                .translation(TheBeyond.MODID + ".config.awareness_mode")
                .defineEnum("awarenessMode", AwarenessMode.PER_PLAYER);
        COMMON_BUILDER.pop();
        */

        COMMON_BUILDER.comment("Deafening / FOV mob-stealth").push("deafening");
        DEAFENING_DISENGAGE = COMMON_BUILDER
                .comment("If true, a deafened mob DROPS an already-acquired player target when the",
                        "player leaves its frontal FOV cone or line of sight (checked twice a second).",
                        "If false, deafening only blocks fresh acquisition. Default: true")
                .define("disengageOnConeExit", true);
        DEAFENING_LOCAL_CAP = COMMON_BUILDER
                .comment("Max eligible (non-immune) mobs within a deafening burst's radius.",
                        "Above this, the burst deafens NOBODY (a crowd notices you anyway);",
                        "the screech and startle still happen. Default: 16")
                .defineInRange("localCap", 16, 0, 1024);
        DEAFENING_GLOBAL_CAP = COMMON_BUILDER
                .comment("Hard safety ceiling on eligible mobs scanned per burst (performance guardrail).",
                        "Default: 64")
                .defineInRange("globalCap", 64, 0, 4096);
        WARDEN_ENRAGE_ANGER = COMMON_BUILDER
                .comment("Anger applied to a Warden when a deafening potion breaks near it.",
                        "80 is vanilla's 'angry' threshold (roars + pursues). Default: 80")
                .defineInRange("wardenEnrageAnger", 80, 0, 150);
        WARDEN_SMELL_RADIUS = COMMON_BUILDER
                .comment("A deafened Warden still senses the player by smell within this radius (blocks).",
                        "Beyond it, the player's vibration-driven anger is suppressed. Default: 4")
                .defineInRange("wardenSmellRadius", 4, 0, 64);
        COMMON_BUILDER.pop();

        COMMON_BUILDER.comment("Create: Aeronautics void sea").push("aeronautics");
        VOID_SEA_OFFSET = COMMON_BUILDER
                .comment("Void sea height relative to the End floor (the auroracite layer at the world's min-Y), in blocks.",
                        "Positive raises the sea; the void-death line stays put. Negative lowers the sea below the floor",
                        "AND lowers the void-death line in step (same 64-block buffer), so contraptions and pilots ride",
                        "the lowered sea instead of voiding out. Default: 2")
                .defineInRange("voidSeaOffsetAboveFloor", 2, -64, 256);
        COMMON_BUILDER.pop();

        COMMON_BUILDER.comment("Gameplay").push("gameplay");
        DROP_TOTEM_OF_RESPITE = COMMON_BUILDER
                .comment("The totem of respite allows you to get your items back after death. Some mods will conflict with this",
                        "The config stops the totem from being obtained during the Bonfire ritual")
                .define("DropTotemOfRespite", true);

        PRISMOGRAPH_RESOLUTION = COMMON_BUILDER
                .comment("The resolution at which the prismograph takes snapshots.",
                        "Higher values look sharper but cost more memory and bandwidth")
                .defineEnum("PrismographResolution", PrismographResolution.x64);

        PRISMOGRAPH_POSTERIZATION = COMMON_BUILDER
                .comment("Posterization quant step: 1 = full color, higher = coarser bands (~10 reads retro).",
                        "Changing this is costless, it is purely to taste")
                .defineInRange("PrismographPosterization", 10, 1, 20);

        OCARINA_MAX_TRINKETS = COMMON_BUILDER
                .comment("Most trinkets one player's ocarina commands at once, nearest first. 0 removes the limit")
                .defineInRange("OcarinaMaxTrinkets", 0, 0, 100000);

        ENADRAKES_RESPECT_MOB_GRIEFING = COMMON_BUILDER
                .comment("Enadrakes follow mobGriefing like vanilla mobs: with it off they stop taking items, planting, harvesting and building refuges")
                .define("EnadrakesRespectMobGriefing", false);

        ENADRAKE_REST_MIN_TICKS = COMMON_BUILDER
                .comment("Shortest rest, in ticks, an enadrake takes after harvesting, planting or feeding a hut")
                .defineInRange("EnadrakeRestMinTicks", 4800, 0, ENADRAKE_REST_LIMIT);
        ENADRAKE_REST_MAX_TICKS = COMMON_BUILDER
                .comment("Longest rest, in ticks. Each rest is drawn between the shortest and this")
                .defineInRange("EnadrakeRestMaxTicks", 7200, 0, ENADRAKE_REST_LIMIT);
        COMMON_BUILDER.pop();

        COMMON_BUILDER.comment("End world generation").push("worldgen");
        BIOME_WIDTH_MULTIPLIER = COMMON_BUILDER
                .comment("EXPERIMENTAL. How wide the End biomes are: 1.0 is the Beyond's original size, 2.0 twice as wide."
                        + " 0 chooses for you: the original size, or twice it when Isleweaver is installed."
                        + " Only new worlds use it, existing worlds keep their size")
                .defineInRange("biomeWidthMultiplier", 0.0, 0.0, 8.0);
        BIOME_HEIGHT_MULTIPLIER = COMMON_BUILDER
                .comment("EXPERIMENTAL. How tall the End biomes are: 1.0 is the Beyond's original size, 2.0 twice as tall, so"
                        + " stacked islands share the same biome more often. 0 chooses for you: the original size, or twice it"
                        + " when Isleweaver is installed. Only new worlds use it, existing worlds keep their size")
                .defineInRange("biomeHeightMultiplier", 0.0, 0.0, 8.0);
        COMMON_BUILDER.pop();

        COMMON_CONFIG = COMMON_BUILDER.build();

        ModConfigSpec.Builder CLIENT_BUILDER = new ModConfigSpec.Builder();

        CLIENT_BUILDER.comment("Visual settings for the End dimension").push("visuals");
        ENABLE_CUSTOM_FOG = CLIENT_BUILDER
                .comment("Enable custom atmospheric End fog.",
                        "When disabled, vanilla End fog is used (no custom distances or shape overrides).",
                        "Distant Horizons also turns it off while it draws far terrain, unless its own vanilla fog option is on.",
                        "Default: true")
                .translation(TheBeyond.MODID + ".config.enable_custom_fog")
                .define("enableCustomFog", true);

        ENABLE_CUSTOM_SKY = CLIENT_BUILDER
                .comment("Enable custom sky renderer.",
                        "When disabled, vanilla End sky renderer is used.",
                        "Default: true")
                .translation(TheBeyond.MODID + ".config.enable_custom_sky")
                .define("enableCustomSky", true);

        CLAMP_WEATHER_LIGHT_MAP = CLIENT_BUILDER
                .comment("Clamp light map values.",
                        "When enabled, the light map is clamped. Useful if you use mods that change the lightmap as well.",
                        "When the Beyond is paired with other mods, there is a chance of the lightmap overspilling into green instead of purple.",
                        "Default: false")
                .translation(TheBeyond.MODID + ".config.clamp_lightmap")
                .define("clampLightMap", false);

        ENABLE_MAIN_ISLAND_CLOUDS = CLIENT_BUILDER
                .comment("Enable swirling clouds in the main island.",
                        "Default: true")
                .translation(TheBeyond.MODID + ".config.enable_swirling_clouds")
                .define("enableSwirlingClouds", true);

        RIFT_DETAIL = CLIENT_BUILDER
                .comment("How fine the place behind a rift is drawn.",
                        "FINER_NEARBY: the closer you are the more detail it shows, and the farther the less.",
                        "A spyglass counts as closer.",
                        "FIXED: 16 pixels per block at any distance.",
                        "Default: FINER_NEARBY")
                .translation(TheBeyond.MODID + ".config.rift_detail")
                .defineEnum("riftDetail", RiftDetail.FINER_NEARBY);

        if (ModList.get().isLoaded("distanthorizons")) {
            RAISE_DH_VERTICAL_QUALITY = CLIENT_BUILDER
                    .comment("While you are in the End, raise Distant Horizons' vertical quality from Medium, its default, to High.",
                            "At Medium it joins far islands to the floor with thin pillars. Leaving the End gives Medium back.",
                            "Any other value, yours or one set by another mod, is left alone.",
                            "Default: true")
                    .translation(TheBeyond.MODID + ".config.raise_dh_vertical_quality")
                    .define("raiseDistantHorizonsVerticalQuality", true);
        }
        CLIENT_BUILDER.pop();

        CLIENT_BUILDER.comment("Pearl mirror reflection").push("mirror");
        MIRROR_OCCLUSION_MODEL_BASED = CLIENT_BUILDER
                .comment("Mirror occlusion shape: true = block's real model (fences show gaps); false = cheaper AABB box. Default: true")
                .translation(TheBeyond.MODID + ".config.mirror_occlusion_model_based")
                .define("occlusionModelBased", true);
        CLIENT_BUILDER.pop();

        CLIENT_CONFIG = CLIENT_BUILDER.build();
    }

}
