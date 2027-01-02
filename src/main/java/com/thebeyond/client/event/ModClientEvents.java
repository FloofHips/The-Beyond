package com.thebeyond.client.event;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import com.simibubi.create.content.equipment.bell.SoulParticle;
import com.thebeyond.BeyondConfig;
import com.thebeyond.TheBeyond;
import com.thebeyond.client.event.specialeffects.EndSpecialEffects;
import com.thebeyond.client.gui.*;
import com.thebeyond.client.model.*;

import com.thebeyond.client.model.equipment.ArmorModel;
import com.thebeyond.client.model.equipment.MultipartArmorModel;
import com.thebeyond.client.particle.*;
import com.thebeyond.client.renderer.*;
import com.thebeyond.client.renderer.blockentities.*;
import com.thebeyond.common.item.*;
import com.thebeyond.common.registry.*;
import com.thebeyond.util.ColorUtils;
import com.thebeyond.util.RenderUtils;
import com.thebeyond.client.particle.BellowJetParticle;
import com.thebeyond.compat.sable.client.BeyondSableClientCompat;
import com.thebeyond.client.renderer.BlockCameraCapture;
import com.thebeyond.mixin.client.BossHealthOverlayAccessor;
import com.thebeyond.client.camera.CameraAim;
import com.thebeyond.common.item.components.Components;
import com.thebeyond.common.camera.Grades;
import com.thebeyond.client.renderer.ItemIconTextures;
import com.thebeyond.common.block.blockentities.MirrorBlockEntity;
import com.thebeyond.client.renderer.MirrorReflection;
import com.thebeyond.common.block.blockentities.ProjectorBlockEntity;
import com.thebeyond.common.entity.RiftEntity;
import com.thebeyond.client.compat.DistantHorizonsCompat;
import com.thebeyond.client.compat.ShaderCompatLib;
import com.thebeyond.compat.sodium.client.SodiumSecondaryView;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.FlameParticle;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.FallingBlockRenderer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.synth.PerlinSimplexNoise;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;

import java.util.*;

import net.neoforged.fml.ModList;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

@SuppressWarnings("unused")
@EventBusSubscriber(modid = TheBeyond.MODID, value = Dist.CLIENT)
public class ModClientEvents {
    protected static Collection<ModelArmorItem> MODEL_ARMOR = new ArrayList<>();
    private static final ResourceLocation AURORA_TEXTURE = ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "textures/environment/aurora.png");
    public static final ResourceLocation CLOUD_MODEL = ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "models/cloud");
    public static final ResourceLocation CLOUD_2_MODEL = ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "models/cloud_2");

    public static final ResourceLocation ROOT_MODEL = ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "models/root_shockwave");

    public static final ResourceLocation ROOT_BOOT = ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "models/root_boot");
    public static final ResourceLocation ROOT_FOOD = ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "models/root_food");
    public static final ResourceLocation ROOT_SHIELD = ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "models/root_shield");
    public static final ResourceLocation ROOT_SWORD = ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "models/root_sword");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/red_concrete.png");

    static RandomSource random = RandomSource.create(254572);
    public static PerlinSimplexNoise gellidVoidNoise = new PerlinSimplexNoise(random, Collections.singletonList(1));
    public static float bossFog = 0;
    public static float effectFog = 1;
    public static float nomadEyes = 0;
    public static float empathy = 0;
    public static float zoomModifier = 1;

    @SubscribeEvent
    public static void onRegisterClientReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener)
                rm -> MirrorReflection.clearModelCache());
        event.registerReloadListener((ResourceManagerReloadListener)
                rm -> ProjectorRenderer.clearModelCache());
        event.registerReloadListener((ResourceManagerReloadListener) rm -> {
            RiftSurfaces.release();
            RiftPrograms.reload(rm);
        });
    }

    @SubscribeEvent
    public static void onTagsUpdated(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.CLIENT_PACKET_RECEIVED) {
            ProjectorRenderer.clearModelCache();
        }
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event){
        EntityRenderers.register(BeyondEntityTypes.ENDERGLOP.get(), EnderglopRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.ENADRAKE.get(), EnadrakeRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.ENATIOUS_TOTEM.get(), EnatiousTotemRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.STALKER.get(), StalkerRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.KNOCKBACK_SEED.get(), KnockBackSeedRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.POISON_SEED.get(), PoisonSeedRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.UNSTABLE_SEED.get(), UnstableSeedRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.LANTERN.get(), LanternRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.ABYSSAL_NOMAD.get(), AbyssalNomadRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.TRINKET.get(), TrinketRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.BAUBLE.get(), LivingBlockRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.TOTEM_OF_RESPITE.get(), TotemOfRespiteRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.GRAVISTAR.get(), ThrownItemRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.SMOKE_FUSE.get(), ThrownItemRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.COILED_STALK.get(), ThrownItemRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.PEARL_BEAD.get(), ThrownItemRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.SIBLING.get(), SiblingRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.RISING_BLOCK.get(), FallingBlockRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.BRUBBLE.get(), BrubbleRenderer::new);
        EntityRenderers.register(BeyondEntityTypes.RIFT.get(), RiftRenderer::new);

        ItemBlockRenderTypes.setRenderLayer(BeyondFluids.GELLID_VOID.get(), RenderType.cutoutMipped());
        ItemBlockRenderTypes.setRenderLayer(BeyondFluids.GELLID_VOID_FLOWING.get(), RenderType.cutoutMipped());
        ItemBlockRenderTypes.setRenderLayer(BeyondBlocks.VOID_FLAME.get(), RenderType.cutout());

        BlockEntityRenderers.register(BeyondBlockEntities.BONFIRE.get(), BonfireRenderer::new);
        BlockEntityRenderers.register(BeyondBlockEntities.MEMOR_FAUCET.get(), MemorFaucetRenderer::new);
        BlockEntityRenderers.register(BeyondBlockEntities.REFUGE.get(), RefugeRenderer::new);
        BlockEntityRenderers.register(BeyondBlockEntities.PROJECTOR.get(), ProjectorRenderer::new);
        if (ModList.get().isLoaded("sable")) {
            BeyondSableClientCompat.registerRenderers();
        }
        if (ModList.get().isLoaded("sodium")) {
            SodiumSecondaryView.install();
        }
    }

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(BeyondMenus.REFUGE.get(), RefugeScreen::new);
        event.register(BeyondMenus.PROJECTOR.get(), ProjectorScreen::new);
        event.register(BeyondMenus.MEMORY_BANK.get(), MemoryBankScreen::new);
    }

    @SubscribeEvent
    public static void onAdditional(ModelEvent.RegisterAdditional event) {
        for (ResourceLocation resourceLocation : Arrays.asList(CLOUD_MODEL, CLOUD_2_MODEL, ROOT_MODEL, ROOT_BOOT, ROOT_FOOD, ROOT_SHIELD, ROOT_SWORD, AuroraBorealisRenderer.AURORA_0_MODEL, AuroraBorealisRenderer.AURORA_1_MODEL, AuroraBorealisRenderer.AURORA_2_MODEL, AuroraBorealisRenderer.AURORA_3_MODEL, AuroraBorealisRenderer.AURORA_CRUMBLING_MODEL)) {
            event.register(ModelResourceLocation.standalone(resourceLocation));
        }
    }
    @SubscribeEvent
    public static void registerLayer(EntityRenderersEvent.RegisterLayerDefinitions event){
        event.registerLayerDefinition(BeyondModelLayers.ENDERDROP_LAYER, EnderdropModel::createBodyLayer);
        event.registerLayerDefinition(BeyondModelLayers.ENDERGLOP_LAYER, EnderglopModel::createBodyLayer);
        event.registerLayerDefinition(BeyondModelLayers.ENADRAKE, EnadrakeModel::createBodyLayer);
        event.registerLayerDefinition(BeyondModelLayers.ENATIOUS_TOTEM, EnatiousTotemModel::createBodyLayer);
        event.registerLayerDefinition(BeyondModelLayers.KNOCKBACK_SEED, KnockBackSeedModel::createBodyLayer);
        event.registerLayerDefinition(BeyondModelLayers.POISON_SEED, PoisonSeedModel::createBodyLayer);
        event.registerLayerDefinition(BeyondModelLayers.UNSTABLE_SEED, UnstableSeedModel::createBodyLayer);
        event.registerLayerDefinition(BeyondModelLayers.LANTERN_LEVIATHAN, LanternLeviathanModel::createBodyLayer);
        event.registerLayerDefinition(BeyondModelLayers.LANTERN_LARGE, LanternLargeModel::createBodyLayer);
        event.registerLayerDefinition(BeyondModelLayers.LANTERN_MEDIUM, LanternMediumModel::createBodyLayer);
        event.registerLayerDefinition(BeyondModelLayers.LANTERN_SMALL, LanternSmallModel::createBodyLayer);
        event.registerLayerDefinition(BeyondModelLayers.ABYSSAL_NOMAD, () -> AbyssalNomadModel.createBodyLayer(CubeDeformation.NONE));
        event.registerLayerDefinition(BeyondModelLayers.ABYSSAL_NOMAD_GLOW, () -> AbyssalNomadModel.createBodyLayer(new CubeDeformation(-0.1f)));
        event.registerLayerDefinition(BeyondModelLayers.STALKER, StalkerModel::createBodyLayer);
        event.registerLayerDefinition(BeyondModelLayers.BRUBBLE, BrubbleModel::createBodyLayer);
        event.registerLayerDefinition(BeyondModelLayers.SIBLING, SiblingModel::createBodyLayer);


        BeyondItems.ITEMS.getEntries().stream()
                .filter(item -> item.get() instanceof ModelArmorItem)
                .map(item -> (ModelArmorItem) item.get())
                .forEach(armor -> {

                    EquipmentSlot slot = armor.getEquipmentSlot();
                    MultipartArmorModel model = armor.getArmorModel();
                    event.registerLayerDefinition(model.getLayerLocation(slot), ArmorModel.wrap(model.getLayerDefinition(slot), model.textureWidth(slot), model.textureHeight(slot)));

                });
    }


    @SubscribeEvent
    public static void registerParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(BeyondParticleTypes.GLOP.get(), sprites
                -> (simpleParticleType, clientLevel, d, e, f, g, h, i)
                -> new GlopParticle(clientLevel, d, e, f, sprites));

        event.registerSpriteSet(BeyondParticleTypes.AURORACITE_STEP.get(), sprites
                -> (simpleParticleType, clientLevel, d, e, f, g, h, i)
                -> new AuroraciteStepParticle(clientLevel, d, e, f, sprites));

        event.registerSpriteSet(BeyondParticleTypes.VOID_FLAME.get(), sprites
                -> new FlameParticle.Provider(sprites));

        event.registerSpriteSet(BeyondParticleTypes.BITE.get(), sprites
                -> new BiteParticle.Provider(sprites));

        event.registerSpriteSet(BeyondParticleTypes.SHIMMER.get(), sprites
                -> new ShimmerParticle.Provider(sprites));

        event.registerSpriteSet(BeyondParticleTypes.EXCLAMATION.get(), sprites
                -> new SmallDisappearingParticle.Provider(sprites));

        event.registerSpriteSet(BeyondParticleTypes.BLOCK_POINT.get(), sprites
                -> new BlockFaceParticle.Provider(sprites));

        event.registerSpriteSet(BeyondParticleTypes.ARROW.get(), sprites
                -> new SmallDisappearingParticle.Provider(sprites));

        event.registerSpriteSet(BeyondParticleTypes.WIND.get(), sprites
                -> new WindParticle.Provider(sprites));

        event.registerSpriteSet(BeyondParticleTypes.SOUL.get(), sprites
                -> new SoulEscapeParticle.Provider(sprites));

        event.registerSpriteSet(BeyondParticleTypes.SMOKE.get(),
                sprites -> new SmokeParticle.Provider(sprites));

        event.registerSpriteSet(BeyondParticleTypes.BELLOW_JET.get(),
                sprites -> new BellowJetParticle.Provider(sprites));

        event.registerSpriteSet(BeyondParticleTypes.PIXEL.get(),
                sprites -> new PixelParticle.Provider(sprites));

        event.registerSpriteSet(BeyondParticleTypes.CIRCLE.get(),
                sprites -> new CircleParticle.Provider(sprites));

        event.registerSpriteSet(BeyondParticleTypes.CLOUD.get(),
                sprites -> new CloudParticle.Provider(sprites));

        event.registerSpriteSet(BeyondParticleTypes.CROSSHAIR.get(),
                sprites -> new CrosshairParticle.Provider(sprites));
    }
    public static void addModelArmor(ModelArmorItem item) {
        MODEL_ARMOR.add(item);
    }

    @SubscribeEvent
    public static void onRegisterShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_entity_depth"),
                    DefaultVertexFormat.NEW_ENTITY), BeyondShaders::setRenderTypeDepthOverlay);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_refuge_gradient"),
                    DefaultVertexFormat.NEW_ENTITY), BeyondShaders::setRefugeGradient);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_mirror"),
                    DefaultVertexFormat.POSITION_COLOR), BeyondShaders::setMirror);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_projector_grade_data"),
                    DefaultVertexFormat.POSITION_TEX), BeyondShaders::setProjectorGradeData);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_projector_dist"),
                    DefaultVertexFormat.POSITION_TEX), BeyondShaders::setProjectorDist);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_projector_dist_peel"),
                    DefaultVertexFormat.POSITION_TEX), BeyondShaders::setProjectorDistPeel);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_projector_dist_entity"),
                    DefaultVertexFormat.NEW_ENTITY), BeyondShaders::setProjectorDistEntity);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_projector_dist_block_entity"),
                    DefaultVertexFormat.NEW_ENTITY), BeyondShaders::setProjectorDistBlockEntity);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_projector_dist_block_entity_peel"),
                    DefaultVertexFormat.NEW_ENTITY), BeyondShaders::setProjectorDistBlockEntityPeel);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_projector_decal"),
                    DefaultVertexFormat.POSITION), BeyondShaders::setProjectorDecal);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_projector_depth_merge"),
                    DefaultVertexFormat.POSITION), BeyondShaders::setProjectorDepthMerge);
        } catch (Exception exception) {
            TheBeyond.LOGGER.error("The Beyond could not register internal shaders! :(", exception);
        }
        // the reload closes the old ones, and a shader that fails to load would leave them in use
        BeyondShaders.setRiftFrame(null);
        BeyondShaders.setRiftPlace(null);
        BeyondShaders.setRiftSheet(null);
        BeyondShaders.setRiftShard(null);
        BeyondShaders.setRiftPicture(null);
        BeyondShaders.setRiftPictureDraw(null);
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_rift_frame"),
                    DefaultVertexFormat.POSITION), BeyondShaders::setRiftFrame);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_rift_place"),
                    DefaultVertexFormat.POSITION), BeyondShaders::setRiftPlace);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_rift_sheet"),
                    DefaultVertexFormat.POSITION), BeyondShaders::setRiftSheet);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_rift_shard"),
                    DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP), BeyondShaders::setRiftShard);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_rift_picture"),
                    DefaultVertexFormat.POSITION), BeyondShaders::setRiftPicture);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "rendertype_rift_picture_draw"),
                    DefaultVertexFormat.NEW_ENTITY), BeyondShaders::setRiftPictureDraw);
        } catch (Exception exception) {
            TheBeyond.LOGGER.error("The Beyond could not register the rift shaders", exception);
        }
    }

    @SubscribeEvent
    public static void colorSetupItem(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> {
            if (tintIndex > 0) return -1;
            net.minecraft.world.item.alchemy.PotionContents contents =
                    stack.getOrDefault(net.minecraft.core.component.DataComponents.POTION_CONTENTS,
                            net.minecraft.world.item.alchemy.PotionContents.EMPTY);
            if (contents.potion().map(h -> h.is(BeyondPotions.DEAFENING.getKey())).orElse(false)) {
                return -12160095;
            }
            return net.minecraft.util.FastColor.ARGB32.opaque(contents.getColor());
        }, net.minecraft.world.item.Items.POTION, net.minecraft.world.item.Items.SPLASH_POTION,
                net.minecraft.world.item.Items.LINGERING_POTION);

        event.register((stack, tintIndex) -> {
            return tintIndex > 0 ? -1 : DyedItemColor.getOrDefault(stack, DyeColor.BLACK.getFireworkColor());
        }, BeyondItems.SMOKE_FUSE.asItem());

        event.register((stack, tintIndex) -> {
            return tintIndex > 0 ? -1 : DyedItemColor.getOrDefault(stack, -10659444);
        }, BeyondItems.MEMORY_BANK.asItem());
    }

    @SubscribeEvent
    public static void colorSetupBlock(RegisterColorHandlersEvent.Block event) {
        BlockColors colors = event.getBlockColors();

        colors.register((state, reader, pos, tintIndex) -> {
            if (pos != null) {
                Vec3 Blue_0 = new Vec3(30, 147, 155);
                Vec3 Blue_1 = new Vec3(32, 123, 187);
                Vec3 Blue_2 = new Vec3(29, 94, 173);
                Vec3 Blue_3 = new Vec3(22, 53, 84);
                Vec3 Blue_4 = new Vec3(29, 94, 173);

                return ColorUtils.getNoiseColor(pos, Blue_0, Blue_1, Blue_2, Blue_3, Blue_3);
            }
            return 0xFFFFFF;
        }, BeyondBlocks.AURORACITE.get());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void dimensionSpecialEffects(RegisterDimensionSpecialEffectsEvent event){
        EndSpecialEffects effects = new EndSpecialEffects();
        event.register(ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "the_end"), effects);
        // another mod may point the End back to the vanilla sky, so ours takes that name too. LOW lets it replace theirs
        event.register(ResourceLocation.withDefaultNamespace("the_end"), effects);
    }

    public static float finalEffectFog(Camera camera) {
        int type = doesMobEffectBlockSky(camera);
        if (type == 0) {
            effectFog = (float) Mth.lerp(0.05, effectFog, 1);
            return (float) Math.clamp(effectFog, 0.05, 1);
        } else if (type == 1) {
            effectFog = (float) Mth.lerp(0.05, effectFog, 0);
            return (float) Math.clamp(effectFog, 0.05, 1);
        }
        effectFog = 1;
        return 1;
    }

    private static int doesMobEffectBlockSky(Camera camera) {
        if (camera.getEntity() instanceof LivingEntity livingentity) {
            if (livingentity.hasEffect(MobEffects.BLINDNESS)) return 1;
            if (livingentity.hasEffect(MobEffects.DARKNESS)) return 2;
        }
        return 0;
    }

    @SubscribeEvent
    public static void onSoundEvent(PlaySoundEvent event) {
        if(Minecraft.getInstance().player != null && Minecraft.getInstance().player.hasEffect(BeyondEffects.DEAFENED)) {
            Minecraft.getInstance().getMusicManager().stopPlaying();
            event.setSound(null);
        }
    }

    /** The deafening potion has no effects of its own since it works by breaking, so its tooltip would say No Effects. */
    @SubscribeEvent
    public static void onItemTooltip(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        net.minecraft.world.item.alchemy.PotionContents contents =
                stack.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
        if (contents == null) return;
        if (contents.potion().map(h -> !h.is(BeyondPotions.DEAFENING.getKey())).orElse(true)) return;

        boolean lingering = stack.is(net.minecraft.world.item.Items.LINGERING_POTION);
        int seconds = (lingering
                ? com.thebeyond.common.event.BeyondDeafeningPotionEvents.LINGER_DURATION
                : com.thebeyond.common.event.BeyondDeafeningPotionEvents.SPLASH_DURATION) / 20;
        net.minecraft.ChatFormatting color = BeyondEffects.DEAFENED.value().getCategory().getTooltipFormatting();
        Component effectLine = Component.translatable("effect.the_beyond.deafened")
                .append(Component.literal(String.format(" (%d:%02d)", seconds / 60, seconds % 60)))
                .withStyle(color);

        var tooltip = event.getToolTip();
        int at = -1;
        for (int i = 0; i < tooltip.size(); i++) {
            if (tooltip.get(i).getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                    && "effect.none".equals(tc.getKey())) {
                at = i;
                break;
            }
        }
        if (at >= 0) tooltip.set(at, effectLine);
        else { at = Math.min(1, tooltip.size()); tooltip.add(at, effectLine); }
        if (stack.is(net.minecraft.world.item.Items.POTION)) {
            tooltip.add(at + 1, Component.translatable("tooltip.the_beyond.deafening_drinkable")
                    .withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC));
        }
    }


    @SubscribeEvent
    public static void onRenderNameTag(RenderNameTagEvent event) {
        if (event.getEntity() != null && event.getEntity() instanceof LivingEntity livingEntity) {
            if (livingEntity.getItemBySlot(EquipmentSlot.HEAD).is(BeyondItems.ETHER_CLOAK.get()))
            if (!event.canRender().isFalse())
                event.setCanRender(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public static void registerClientExtensions(RegisterClientExtensionsEvent event) {
        BeyondItems.ITEMS.getEntries().stream()
                .filter(item -> item.get() instanceof ModelArmorItem)
                .map(item -> (ModelArmorItem) item.get())
                .forEach(armor -> {
                    event.registerItem(new IClientItemExtensions() {
                        @Override
                        @NotNull
                        public HumanoidModel<?> getHumanoidArmorModel(LivingEntity entity, ItemStack stack, EquipmentSlot slot, HumanoidModel<?> original) {
                            ArmorModel part = armor.getArmorModel().getModelPart(slot);
                            part.setup(entity, stack, slot, original);
                            return part;
                        }

                        @Override
                        public HumanoidModel<?> getGenericArmorModel(LivingEntity entity, ItemStack stack, EquipmentSlot slot, HumanoidModel<?> original) {
                            return getHumanoidArmorModel(entity, stack, slot, original);
                        }
                    }, armor);
                });
        //MODEL_ARMOR.clear();

        event.registerFluidType(new IClientFluidTypeExtensions() {
            private static final ResourceLocation STILL = ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID,"block/gellid_void/gellid_void_0"),
                    FLOW = ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID,"block/gellid_void/gellid_void_flowing_0"),
                    OVERLAY = ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID,"block/gellid_void/gellid_void_0"),
                    VIEW_OVERLAY = ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID,"textures/block/gellid_void/gellid_void_0.png");

            @Override
            public ResourceLocation getStillTexture() {
                return STILL;
            }
            @Override
            public ResourceLocation getFlowingTexture() {
                return FLOW;
            }
            @Override
            public ResourceLocation getOverlayTexture() {
                return OVERLAY;
            }
            @Override
            public ResourceLocation getStillTexture(FluidState state, BlockAndTintGetter getter, BlockPos pos) {
                if (pos == null) return STILL;
                int offset = (getVoidWaveOffset(pos.getX(), pos.getY(), pos.getZ())) % 39;
                return ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID,"block/gellid_void/gellid_void_" + Mth.abs(offset));
            }

            @Override
            public ResourceLocation getFlowingTexture(FluidState state, BlockAndTintGetter getter, BlockPos pos) {
                if (pos == null) return FLOW;
                int offset = (getVoidWaveOffset(pos.getX(), pos.getY(), pos.getZ())) % 39;
                return ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID,"block/gellid_void/gellid_void_flowing_" + Mth.abs(offset));
            }

            public int getVoidWaveOffset(int x, int y, int z){
                double noiseX = x * 0.05;
                double noiseZ = z * 0.05;

                double noiseValue = gellidVoidNoise.getValue(noiseX, noiseZ, true);

                int noiseOffset = (int) (((noiseValue + 1.0) * 0.5) * 39);

                int totalOffset = (noiseOffset + Mth.abs(y)) % 40;

                return Mth.clamp(totalOffset, 0, 39);
            }

            @Override
            public ResourceLocation getRenderOverlayTexture(Minecraft mc) {
                return VIEW_OVERLAY;
            }


            @Override
            public Vector3f modifyFogColor(Camera camera, float partialTick, ClientLevel level, int renderDistance, float darkenWorldAmount, Vector3f fluidFogColor) {
                return new Vector3f(0.3f, 0, 0.5f);
            }

            @Override
            public void modifyFogRender(Camera camera, FogRenderer.FogMode mode, float renderDistance, float partialTick, float nearDistance, float farDistance, FogShape shape) {
                nearDistance = 0F;
                farDistance = 3f;

                if (farDistance > renderDistance) {
                    farDistance = renderDistance;
                    shape = FogShape.SPHERE;
                }

                RenderSystem.setShaderFogStart(nearDistance);
                RenderSystem.setShaderFogEnd(farDistance);
                RenderSystem.setShaderFogShape(shape);
            }
        }, BeyondFluids.GELLID_VOID_TYPE.get());
    }

    @SubscribeEvent
    public static void renderGui(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "nomad_eyes"), new NomadsBlessingOverlay());
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "empathy"), new EmpathyOverlay());
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "camera_viewfinder"), new CameraViewfinderLayer());
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "ocarina"), new OcarinaOverlay());
        event.registerBelowAll(ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "snapshot"), new SnapshotScreen());
    }

    @SubscribeEvent
    public static void followDistantHorizonsQuality(ClientTickEvent.Post event) {
        DistantHorizonsCompat.followDimension(Minecraft.getInstance().level);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!CameraAim.isAiming()) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        boolean holding = player != null
                && (player.getMainHandItem().getItem() instanceof PrismographBlockItem
                || player.getOffhandItem().getItem() instanceof PrismographBlockItem);
        if (!holding) {
            CameraAim.clear();
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.player!=null)
                mc.player.playSound(BeyondSoundEvents.PRISMOGRAPH_CLOSE.value(), 0.5f, 1);
        }
    }

    private static final ResourceLocation CAMERA_VIEWFINDER_LAYER =
            ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "camera_viewfinder");

    public static boolean aimingWithCamera() {
        if (!CameraAim.isAiming()) {
            return false;
        }
        Player player = Minecraft.getInstance().player;
        if (!Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
            CameraAim.clear();
            player.playSound(BeyondSoundEvents.PRISMOGRAPH_CLOSE.value(), 0.5f, 1);
            player.displayClientMessage(Component.translatable("screen.the_beyond.prismograph.first_person"), true);
            return false;
        };

        return player != null
                && (player.getMainHandItem().getItem() instanceof PrismographBlockItem
                || player.getOffhandItem().getItem() instanceof PrismographBlockItem);
    }

    @SubscribeEvent
    public static void onCameraHudHide(RenderGuiLayerEvent.Pre event) {
        if (aimingWithCamera() && !event.getName().equals(CAMERA_VIEWFINDER_LAYER)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onCameraHideHand(RenderHandEvent event) {
        if (aimingWithCamera()) {
            event.setCanceled(true);
        }
        if (event.getHand() == InteractionHand.MAIN_HAND && event.getItemStack().has(BeyondComponents.SNAPSHOT_PIXELS)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onCameraEscape(ScreenEvent.Opening event) {
        if (aimingWithCamera() && !event.getNewScreen().isPauseScreen()) {
            event.setCanceled(true);
            CameraAim.clear();

            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.player!=null)
                mc.player.playSound(BeyondSoundEvents.PRISMOGRAPH_CLOSE.value(), 0.5f, 1);
        }
    }

    @SubscribeEvent
    public static void onCameraClick(InputEvent.InteractionKeyMappingTriggered event) {
        if (!aimingWithCamera()) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        Minecraft mc = Minecraft.getInstance();
        if (event.isUseItem()) {
            InteractionHand hand = mc.player.getMainHandItem().getItem() instanceof PrismographBlockItem
                    ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            mc.gameMode.useItem(mc.player, hand);
        }
        if (event.isAttack()) {
            CameraAim.clear();
            mc.player.playSound(BeyondSoundEvents.PRISMOGRAPH_CLOSE.value(), 0.5f, 1);
        }
    }

    @SubscribeEvent
    public static void onCameraZoom(InputEvent.MouseScrollingEvent event) {
        if (aimingWithCamera()) {
            zoomModifier = Math.clamp((float) (zoomModifier - event.getScrollDeltaY()*0.2f),0,1.5f);
            Minecraft.getInstance().cameraEntity.playSound(BeyondSoundEvents.PRISMOGRAPH_ZOOM.get(),1, Math.clamp(2-zoomModifier, 1f, 2f));
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onCameraZoom(ComputeFovModifierEvent event) {
        if (aimingWithCamera()) {
            event.setNewFovModifier(zoomModifier);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCameraFov(ViewportEvent.ComputeFov event) {
        if (!event.usedConfiguredFov()) return;
        if (BlockCameraCapture.isCapturingSelf()) {
            CameraAim.View shot = CameraAim.shot();
            if (shot != null) event.setFOV(shot.fov());
        } else if (!BlockCameraCapture.isCapturing() && aimingWithCamera()) {
            // the angles of the entity, since what other mods add to the camera would count twice in the photo
            Entity eye = event.getCamera().getEntity();
            float pt = (float) event.getPartialTick();
            CameraAim.recordView(event.getFOV(), eye.getViewYRot(pt), eye.getViewXRot(pt));
        }
    }



    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        SnapshotTextures.clear();
        BlockCameraCapture.release();
        ItemIconTextures.release();
        RiftSurfaces.release();
        RiftShards.release();
        ProjectorDepthMap.clear();
    }

    // a dimension change drops the old client level without telling its block entities and rifts, so they would stay listed
    @SubscribeEvent
    public static void onClientLevelUnload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        MirrorBlockEntity.LOADED.removeIf(be -> be.getLevel() == event.getLevel());
        ProjectorBlockEntity.LOADED.removeIf(be -> be.getLevel() == event.getLevel());
        RiftEntity.LOADED.removeIf(rift -> rift.level() == event.getLevel());
    }

    @SubscribeEvent
    public static void onRegisterTooltipFactories(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(SnapshotTooltip.class,
                ClientSnapshotTooltip::new);
        event.register(PrismographTooltip.class,
                ClientCameraTooltip::new);
    }

    private static final int FRAME_PHOTO_SIZE = 16;

    @SubscribeEvent
    public static void onRenderItemInFrame(RenderItemInFrameEvent event) {
        ItemStack stack = event.getItemStack();
        Components.SnapshotPixelsComponent px =
                stack.get(BeyondComponents.SNAPSHOT_PIXELS.get());
        if (px == null || !px.isRenderable()) {
            return;
        }

        ResourceLocation tex = SnapshotTextures.getDownsampled(px, Grades.NONE, FRAME_PHOTO_SIZE);

        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(0.0F, 0.0F, -0.005F);

        PoseStack.Pose last = pose.last();
        VertexConsumer vc = event.getMultiBufferSource().getBuffer(RenderType.entityCutoutNoCull(tex));
        int light = event.getItemFrameEntity() instanceof GlowItemFrame ? 15728850 : event.getPackedLight(); // full-bright so it reads in the dark

        frameVertex(vc, last, -0.5F,  0.5F, 1F, 0F, light);
        frameVertex(vc, last,  0.5F,  0.5F, 0F, 0F, light);
        frameVertex(vc, last,  0.5F, -0.5F, 0F, 1F, light);
        frameVertex(vc, last, -0.5F, -0.5F, 1F, 1F, light);

        pose.popPose();
        event.setCanceled(true);
    }

    private static void frameVertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float u, float v, int light) {
        vc.addVertex(pose, x, y, 0F)
                .setColor(255, 255, 255, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, 0F, 0F, 1F);
    }

    @SubscribeEvent
    public static void onRenderFramePre(RenderFrameEvent.Pre event) {
        BlockCameraCapture.runQueued();
        ItemIconTextures.runQueued();
    }

    // ahead of the mirrors, which draw entities at this same stage
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRiftSurfacePaint(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
            RiftSurfaces.paint(event.getCamera(), event.getModelViewMatrix(), event.getFrustum(), event.getPartialTick());
        }
    }

    @SubscribeEvent
    public static void onRiftLightDraw(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_WEATHER && event.getLevelRenderer().getParticlesTarget() == null) {
            RiftRenderer.drawLights();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRiftShardsDraw(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            RiftShards.draw(event);
        }
    }

    @SubscribeEvent
    public static void onMirrorReflectionCapture(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
            return;
        }
        if (MirrorBlockEntity.LOADED.isEmpty()) {
            return;
        }
        MirrorReflection.capture(
                event.getProjectionMatrix(),
                event.getModelViewMatrix(),
                event.getCamera(),
                event.getFrustum(),
                event.getPartialTick().getGameTimeDeltaPartialTick(true));
    }

    @SubscribeEvent
    public static void onMirrorDraw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        if (MirrorBlockEntity.LOADED.isEmpty()) {
            return;
        }
        MirrorReflection.draw(
                event.getCamera(),
                event.getPoseStack(),
                event.getPartialTick().getGameTimeDeltaPartialTick(true));
    }

    @SubscribeEvent
    public static void onProjectorDepthCapture(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
            return;
        }
        if (ProjectorBlockEntity.LOADED.isEmpty() || !ProjectorRenderer.deferredAvailable()) {
            return;
        }
        ProjectorDepthMap.capture(event.getCamera(), event.getFrustum(),
                event.getPartialTick().getGameTimeDeltaPartialTick(true));
    }

    @SubscribeEvent
    public static void onProjectorDecalDraw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        if (ProjectorBlockEntity.LOADED.isEmpty() || !ProjectorRenderer.deferredAvailable()) {
            return;
        }
        ProjectorDepthMap.captureEntitiesPostFinal(
                event.getPartialTick().getGameTimeDeltaPartialTick(true));
        RiftProjection.gather(event);
        ProjectorDeferredDecal.draw(
                event.getProjectionMatrix(), event.getModelViewMatrix(),
                ShaderCompatLib.isShaderPackActive());
        RiftProjection.draw(event);
    }

    @SubscribeEvent
    public static void renderLast(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            drawCracks(event);
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) {
            return;
        }

        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.mul(event.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        try {
            drawLast(event);
        } finally {
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static void drawLast(RenderLevelStageEvent event) {
        //renderRefugeDebug(event);

        Entity camEntity = event.getCamera().getEntity();
        if (camEntity == null || camEntity.level().dimension() != Level.END) return;

        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null) return;
        Level level = player.level();

        PoseStack poseStack = event.getPoseStack();
        Vec3 camPos = event.getCamera().getPosition();

        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);

        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();


        float time = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(true);

        if (!(Math.sqrt(player.getX() * player.getX() + player.getZ() * player.getZ())>300)) {

            // shouldCreateWorldFog() misses command bossbars, so any overlay entry also counts
            boolean bossActive = Minecraft.getInstance().gui.getBossOverlay().shouldCreateWorldFog();
            if (!bossActive) {
                var overlay = Minecraft.getInstance().gui.getBossOverlay();
                if (overlay instanceof BossHealthOverlayAccessor accessor) {
                    bossActive = !accessor.the_beyond$getEvents().isEmpty();
                }
            }
            if (bossActive) {
                bossFog = Mth.lerp(0.05f , bossFog, 1);
            } else {
                bossFog = Mth.lerp(0.05f , bossFog, 0);
            }
            if (bossFog != 0) {
                renderClouds(poseStack, 132, 50, time/50f, CLOUD_MODEL, bufferSource);
                renderClouds(poseStack, 122, 90,time/80f, CLOUD_2_MODEL, bufferSource);
                renderClouds(poseStack, 112, 200,time/200f, CLOUD_2_MODEL, bufferSource);
            }
        }
        AuroraBorealisRenderer.renderAurora(poseStack, time, bufferSource, event, mc, player, level);

        bufferSource.endBatch();
        poseStack.popPose();
    }

    private static void drawCracks(RenderLevelStageEvent event) {
        Entity camEntity = event.getCamera().getEntity();
        if (camEntity == null || camEntity.level().dimension() != Level.END || Minecraft.getInstance().player == null) return;

        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource bufferSource = Minecraft.getInstance().renderBuffers().bufferSource();

        poseStack.pushPose();
        EndSpecialEffects.renderCracksWorld(poseStack, bufferSource);
        bufferSource.endBatch();
        poseStack.popPose();
    }

    public static void renderClouds(PoseStack poseStack, float translate, float scale, float time, ResourceLocation model, MultiBufferSource.BufferSource buffer) {
        if (BeyondConfig.ENABLE_MAIN_ISLAND_CLOUDS.isFalse()) return;
        poseStack.pushPose();
        boolean flag = scale == 50;

        float trueScale = flag ? scale : scale * bossFog;

        poseStack.translate(0.5, 0.5, 0.5);
        poseStack.mulPose(Axis.YP.rotation(time));
        poseStack.translate(0, translate, 0);
        poseStack.translate(0, (1 - bossFog) * (flag ? 20 : 50), 0);
        poseStack.scale(trueScale, trueScale / 2f, trueScale);

        poseStack.mulPose(Axis.XP.rotation((float) -Math.PI/2f));
        poseStack.translate(-0.5, -0.5, -0.5);


        RenderUtils.renderModel(model, poseStack, buffer.getBuffer(RenderType.cutout()), 255, OverlayTexture.NO_OVERLAY);

        poseStack.popPose();
    }


}
