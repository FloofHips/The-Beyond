package com.thebeyond.common.registry;

import com.google.common.collect.Sets;
import com.thebeyond.common.block.*;
import com.thebeyond.common.fluid.GellidVoidBlock;
import com.thebeyond.util.BlockUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.LinkedHashSet;
import java.util.function.Supplier;

import static com.thebeyond.TheBeyond.MODID;

@SuppressWarnings("unused")
public class BeyondBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);

    public static LinkedHashSet<DeferredHolder<Item, BlockItem>> CREATIVE_TAB_ITEMS = Sets.newLinkedHashSet();

    public static final DeferredBlock<Block> VOID_FLAME = registerBlockWithoutItem("void_flame",
            () -> new VoidFlameBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE)
                    .sound(SoundType.SHROOMLIGHT)
                    .replaceable()
                    .noCollission()
                    .instabreak()
                    .noOcclusion()
                    .noLootTable()
                    .lightLevel(state -> 15))

    );
    public static final DeferredBlock<Block> VOID_CRYSTAL = registerBlockWithoutItem("void_crystal",
            () -> new VoidCrystalBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE)
                    .sound(BeyondSoundTypes.VOID_CRYSTAL)
                    .noOcclusion()
                    .strength(1.0F, 0.1F)
                    .offsetType(BlockBehaviour.OffsetType.XZ)
                    .dynamicShape())

    );
    public static final DeferredBlock<GellidVoidBlock> GELLID_VOID = registerBlockWithoutItem("gellid_void_block",
            () -> new GellidVoidBlock(BeyondFluids.GELLID_VOID_FLOWING.get(), BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE)
                    .forceSolidOff()
                    .noCollission()
                    .noOcclusion()
                    .replaceable())
    );
    public static final DeferredBlock<Block> BLEEDING_THORN = registerBlock("bleeding_thorn",
            () -> new BleedingThornsBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_RED)
                    .strength(1.0F, 1.0F)
                    .sound(SoundType.NETHER_WOOD))
    );
    public static final DeferredBlock<Block> BLINDING_THORN = registerBlock("blinding_thorn",
            () -> new BlindingThornsBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.0F, 1.0F)
                    .sound(SoundType.NETHER_WOOD))
    );
    public static final DeferredBlock<Block> ENGRAVED_END_STONE = registerBlock("engraved_end_stone", () -> new Block(BlockBehaviour.Properties.of()
            .mapColor(MapColor.SAND)
            .requiresCorrectToolForDrops()
            .strength(3.0F, 9.0F)
            .sound(BeyondSoundTypes.END_STONE))
    );
    public static final DeferredBlock<Block> ECTOPLASM = registerBlockWithoutItem("ectoplasm", () -> new EctoplasmBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.SNOW)
            .sound(BeyondSoundTypes.ECTOPLASM)
            .noOcclusion())
    );
    public static final DeferredBlock<Block> MEMOR = registerBlock("memor", () -> new Block(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOL)
            .requiresCorrectToolForDrops()
            .strength(-1, 3600000F)
            .sound(BeyondSoundTypes.MEMOR))
    );
    public static final DeferredBlock<Block> CHISELED_MEMOR = registerBlock("chiseled_memor", () -> new Block(
            BlockBehaviour.Properties.ofFullCopy(MEMOR.get())));
    public static final DeferredBlock<Block> MEMOR_PILLAR = registerBlock("memor_pillar", () -> new RotatedPillarBlock(
            BlockBehaviour.Properties.ofFullCopy(MEMOR.get())));
    public static final DeferredBlock<Block> MEMOR_STAIRS = registerBlock("memor_stairs", () -> new StairBlock(
            MEMOR.get().defaultBlockState(),
            BlockBehaviour.Properties.ofFullCopy(MEMOR.get())));
    public static final DeferredBlock<Block> MEMOR_FAUCET = registerBlock("memor_faucet", () -> new MemorFaucetBlock(
            BlockBehaviour.Properties.ofFullCopy(MEMOR.get()).noOcclusion()), Rarity.EPIC);

    public static final DeferredBlock<Block> BONFIRE = registerBlock("bonfire", () -> new BonfireBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.GLOW_LICHEN)
            .strength(50, 50)
            .noOcclusion()
            .sound(BeyondSoundTypes.BONFIRE))
    );
    public static final DeferredBlock<Block> RIFT_LIGHT = registerBlockWithoutItem("rift_light",
            () -> new RiftLightBlock(BlockBehaviour.Properties.of()
                    .sound(SoundType.EMPTY)
                    .replaceable()
                    .noCollission()
                    .noLootTable()
                    .randomTicks()
                    .pushReaction(PushReaction.DESTROY)
                    .lightLevel(state -> state.getValue(RiftLightBlock.LEVEL))));
    // placeholders of the organic network, whose look is still to be chosen
    public static final DeferredBlock<Block> ORG_TUBE = registerBlockWithoutItem("org_tube",
            () -> new OrganicTissueBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.TERRACOTTA)));
    public static final DeferredBlock<Block> ORG_ROOT = registerBlockWithoutItem("org_root",
            () -> new OrganicTissueBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.TERRACOTTA)));
    public static final DeferredBlock<Block> ORG_FILM = registerBlockWithoutItem("org_film",
            () -> new OrganicFilmBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.GLASS)));
    public static final DeferredBlock<Block> ORG_NUCLEUS = registerBlockWithoutItem("org_nucleus",
            () -> new OrganicBulbBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.STONE).mapColor(MapColor.COLOR_PURPLE)
                    .destroyTime(OrganicBulbBlock.NUCLEUS_HARDNESS)));
    public static final DeferredBlock<Block> ORG_BULB = registerBlockWithoutItem("org_bulb",
            () -> new OrganicBulbBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.STONE).mapColor(MapColor.GOLD)
                    .destroyTime(OrganicBulbBlock.BULB_HARDNESS)));
    public static final DeferredBlock<Block> PORTELAIN = registerBlock("portelain", () -> new Block(BlockBehaviour.Properties.of()
            .mapColor(MapColor.ICE)
            .requiresCorrectToolForDrops()
            .strength(1.5F, 6.0F)
            .sound(SoundType.NETHER_BRICKS))
    );
    public static final DeferredBlock<Block> GUSTER = registerBlock("guster", () -> new GusterBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.ICE)
            .requiresCorrectToolForDrops()
            .strength(1.5F, 6.0F)
            .sound(SoundType.NETHER_BRICKS))
    );

    public static final DeferredBlock<Block> PORTELAIN_PILLAR = registerBlock("portelain_pillar", () -> new RotatedPillarBlock(
            BlockBehaviour.Properties.ofFullCopy(PORTELAIN.get()).sound(SoundType.NETHER_BRICKS)));
    public static final DeferredBlock<Block> AMPHORA = registerBlock("amphora", () -> new AmphoraBlock(
            BlockBehaviour.Properties.ofFullCopy(PORTELAIN.get()).sound(SoundType.DECORATED_POT)));
    public static final DeferredBlock<Block> PORTELAIN_TILES = registerBlock("portelain_tiles", () -> new Block(
            BlockBehaviour.Properties.ofFullCopy(PORTELAIN.get()).sound(SoundType.NETHER_BRICKS)));
    public static final DeferredBlock<Block> PORTELAIN_MOSAIC = registerBlock("portelain_mosaic", () -> new GlazedTerracottaBlock(
            BlockBehaviour.Properties.ofFullCopy(PORTELAIN.get()).sound(SoundType.NETHER_BRICKS)));
    public static final DeferredBlock<Block> PORTELAIN_DOOR = registerBlock("portelain_door", () -> new DoorBlock(
            BeyondBlockSetTypes.PORTELAIN,
            BlockBehaviour.Properties.ofFullCopy(PORTELAIN.get()).noOcclusion().pushReaction(PushReaction.DESTROY)));
    public static final DeferredBlock<Block> PORTELAIN_STAIRS = registerBlock("portelain_stairs", () -> new StairBlock(
            PORTELAIN.get().defaultBlockState(),
            BlockBehaviour.Properties.ofFullCopy(PORTELAIN.get()).sound(SoundType.NETHER_BRICKS)));
    public static final DeferredBlock<Block> PORTELAIN_SLAB = registerBlock("portelain_slab", () -> new SlabBlock(
            BlockBehaviour.Properties.ofFullCopy(PORTELAIN.get()).sound(SoundType.NETHER_BRICKS)));
    public static final DeferredBlock<Block> PORTELAIN_WALL = registerBlock("portelain_wall", () -> new WallBlock(
            BlockBehaviour.Properties.ofFullCopy(PORTELAIN.get()).sound(SoundType.NETHER_BRICKS)));

    public static final DeferredBlock<Block> AURORACITE = registerBlock("auroracite",
            () -> new AuroraciteBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_BLUE)
                    .strength(-1, 3600000F)
                    .sound(BeyondSoundTypes.AURORACITE)
                    .isValidSpawn((s, l, p, type) -> type == BeyondEntityTypes.RIFT.get())
                    .isSuffocating((s, l, p) -> false)
                    .isViewBlocking((s, l, p) -> false))
    );
    public static final DeferredBlock<Block> STARDUST = registerBlock("stardust",
            () -> new StardustBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SNOW)
                    .sound(SoundType.SMALL_AMETHYST_BUD)
                    .noOcclusion()
                    .noCollission())
    );
    //Attracta Expanse
    public static final DeferredBlock<Block> POLAR_PILLAR = registerBlock("polar_pillar",
            () -> new PolarPillarBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .lightLevel(PolarPillarBlock.STATE_TO_LUMINANCE)
                    .strength(2F, 12.0F)
                    .randomTicks())
    );
    public static final DeferredBlock<Block> POLAR_BULB = registerBlock("polar_bulb",
            () -> new PolarBulbBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .lightLevel(PolarBulbBlock.STATE_TO_LUMINANCE)
                    .strength(2F, 12.0F)
                    .randomTicks())
    );
    public static final DeferredBlock<Block> POLAR_ANTENNA = registerBlock("polar_antenna",
            () -> new PolarAntennaBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .lightLevel(PolarAntennaBlock.STATE_TO_LUMINANCE)
                    .randomTicks()
                    .forceSolidOff()
                    .noCollission()
                    .noOcclusion()
                    .strength(0.5F, 8.0F)
                    .sound(BeyondSoundTypes.POLAR_ANTENNA)
                    .offsetType(BlockBehaviour.OffsetType.XZ))
    );
    public static final DeferredBlock<Block> FERROJELLY_BLOCK = registerBlock("ferrojelly_block",
            () -> new FerroJellyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE)
                    .noOcclusion()
                    .sound(SoundType.SLIME_BLOCK))
    );
    public static final DeferredBlock<Block> PLATE_BLOCK = registerBlock("plate_block",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(3.5F, 12.0F)
                    .sound(BeyondSoundTypes.PLATE_BLOCK))
    );
    public static final DeferredBlock<Block> PLATED_END_STONE = registerBlock("plated_end_stone",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.DEEPSLATE)
                    .strength(3.0F, 11.0F)
                    .sound(BeyondSoundTypes.PLATED_END_STONE_BLOCK))
    );
    public static final DeferredBlock<Block> MAGNOLILLY = registerBlockWithoutItem("magnolilly",
            () -> new MagnolillyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .sound(SoundType.ANCIENT_DEBRIS)
                    .forceSolidOff()
                    .noCollission()
                    .noOcclusion()
                    .offsetType(BlockBehaviour.OffsetType.XZ))

    );

    //PeerLands
    public static final DeferredBlock<Block> OBIROOT_SPROUT = registerBlock("obiroot_sprout",
              () -> new ObirootSproutBlock(BlockBehaviour.Properties.of()
                      .mapColor(MapColor.WARPED_STEM)
                      .sound(SoundType.NETHER_WOOD))
    );
    public static final DeferredBlock<Block> OBIROOT = registerBlock("obiroot",
            () -> new ParanoiaBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WARPED_STEM)
                    .strength(2.0F, 2.0F)
                    .sound(SoundType.NETHER_WOOD))
    );
    public static final DeferredBlock<Block> PEEPING_OBIROOT = registerBlock("peeping_obiroot",
            () -> new ParanoiaBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WARPED_STEM)
                    .strength(2.0F, 2.0F)
                    .sound(SoundType.NETHER_WOOD))
    );
    public static final DeferredBlock<Block> OBIROOT_ARM = registerBlock("obiroot_arm",
            () -> new BranchBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WARPED_STEM)
                    .strength(1.0F, 1.0F)
                    .sound(SoundType.NETHER_WOOD))
    );
    public static final DeferredBlock<Block> XYLEM = registerBlock("xylem",
            () -> new RotatedPillarBlock(
            BlockBehaviour.Properties.ofFullCopy(OBIROOT.get())
                    .mapColor(MapColor.COLOR_LIGHT_BLUE)
                    .sound(SoundType.NETHER_WOOD))
    );
    public static final DeferredBlock<Block> ENADRAKE_HUT = registerBlock("enadrake_hut",
            () -> new EnadrakeHutBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SAND)
                    .strength(2.0F, 2.0F)
                    .requiresCorrectToolForDrops()
                    .sound(BeyondSoundTypes.END_STONE))
    );
    public static final DeferredBlock<Block> ENADRAKE_FLARE = registerBlock("enadrake_flare",
            () -> new EnadrakeFlareBlock(Block.Properties.of()
                    .mapColor(MapColor.ICE)
                    .strength(2.0F, 2.0F)
                    .sound(SoundType.METAL)),
            Rarity.RARE
    );
    public static final DeferredBlock<Block> ENATIOUS_TOTEM_SEED = registerBlock("enatious_totem_seed",
            () -> new EnatiousTotemSeedBlock(Block.Properties.of()
                    .mapColor(MapColor.ICE)
                    .strength(2.0F, 2.0F)
                    .sound(SoundType.METAL))
    );
    public static final DeferredBlock<Block> REFUGE = registerBlock("refuge",
            () -> new RefugeBlock(Block.Properties.of()
                    .mapColor(MapColor.ICE)
                    .strength(4.0F, 32.0F)
                    .noOcclusion()
                    .sound(BeyondSoundTypes.REFUGE)),
            Rarity.RARE
    );

    public static final DeferredBlock<Block> ZYMOTE = registerBlock("zymote",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.TERRACOTTA_LIGHT_BLUE)
                    .strength(0.3F, 0.0F)
                    .sound(SoundType.NYLIUM))
    );
    public static final DeferredBlock<Block> REACHING_ZYMOTE = registerBlock("reaching_zymote",
            () -> new FloorGrowthBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.TERRACOTTA_LIGHT_BLUE)
                    .replaceable()
                    .noCollission()
                    .instabreak()
                    .sound(SoundType.CHERRY_SAPLING)
                    .offsetType(BlockBehaviour.OffsetType.XZ)
                    .pushReaction(PushReaction.DESTROY))
    );
    public static final DeferredBlock<Block> CREEPING_ZYMOTE = registerBlock("creeping_zymote",
            () -> new GlowLichenBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.TERRACOTTA_LIGHT_BLUE)
                    .replaceable()
                    .noCollission()
                    .instabreak()
                    .sound(SoundType.CHERRY_SAPLING)
                    .pushReaction(PushReaction.DESTROY))
    );

    public static final DeferredBlock<Block> GAUSSANITE = registerBlock("gaussanite",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.TERRACOTTA_CYAN)
                    .strength(1.5F, 2.0F)
                    .sound(SoundType.TUFF))
    );

    public static final DeferredBlock<Block> GAUSS_VENT = registerBlock("gauss_vent",
            () -> new GaussVentBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.5F, 2.0F)
                    .sound(SoundType.TUFF))
    );

    public static final DeferredBlock<Block> SOOT_BLOCK = registerBlock("soot_block",
            () -> new SootBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(0.3F, 0.0F)
                    .sound(SoundType.SAND))
    );

    public static final DeferredBlock<Block> MOLTEN_METAL = registerBlock("molten_metal",
            () -> new MoltenMetalBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_ORANGE)
                    .strength(0.5F, 0.5F)
                    .sound(BeyondSoundTypes.PLATE_BLOCK))
    );

    public static final DeferredBlock<Block> BRITTLE_METAL = registerBlock("brittle_metal",
            () -> new BrittleMetalBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_GRAY)
                    .strength(0.5F, 0.5F)
                    .sound(BeyondSoundTypes.BRITTLE_METAL))
    );

    private static void playBrittleMetalRainSound(Level level, BlockPos pos) {
        if (!level.isRainingAt(pos.above())) return;
        if (level.dimension() != Level.OVERWORLD) return;
        if (level.getBlockState(pos.offset(1,0,0)).is(BeyondTags.BRITTLE_METAL_BLOCKS) && level.random.nextBoolean()) return;
        if (level.random.nextFloat() < 0.3f) {
          level.playLocalSound(pos, BeyondSoundEvents.BRITTLE_METAL_RAIN.get(), SoundSource.WEATHER, 0.7f, 0.8f+ level.random.nextFloat(), true);
        }
    }

    public static final DeferredBlock<Block> BRITTLE_METAL_BLOCK = registerBlock("brittle_metal_block",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_GRAY)
                    .strength(0.5F, 0.5F)
                    .sound(BeyondSoundTypes.BRITTLE_METAL)) {
                @Override
                public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
                    playBrittleMetalRainSound(level, pos);
                    super.animateTick(state, level, pos, random);
                }
            }
    );


    public static final DeferredBlock<Block> BRITTLE_METAL_STAIRS = registerBlock("brittle_metal_stairs", () -> new StairBlock(
            BRITTLE_METAL.get().defaultBlockState(),
            BlockBehaviour.Properties.ofFullCopy(BRITTLE_METAL.get())) {
        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            playBrittleMetalRainSound(level, pos);
            super.animateTick(state, level, pos, random);
        }
    });

    public static final DeferredBlock<Block> BRITTLE_METAL_SLAB = registerBlock("brittle_metal_slab", () -> new SlabBlock(
            BlockBehaviour.Properties.ofFullCopy(BRITTLE_METAL.get())) {
        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            playBrittleMetalRainSound(level, pos);
            super.animateTick(state, level, pos, random);
        }
    });

    public static final DeferredBlock<Block> BRITTLE_METAL_DOOR = registerBlock("brittle_metal_door", () -> new WearyDoorBlock(
            BeyondBlockSetTypes.BRITTLE_METAL,
            BlockBehaviour.Properties.ofFullCopy(BRITTLE_METAL_BLOCK.get()).noOcclusion().pushReaction(PushReaction.DESTROY)));

    public static final DeferredBlock<Block> PROJECTOR = registerBlock("projector", () -> new ProjectorBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.TERRACOTTA_PURPLE)
            .strength(1.5F)
            .noOcclusion()
            .sound(SoundType.METAL)));
    // No item: pinhole_camera places this block.
    public static final DeferredBlock<Block> PRISMOGRAPH = registerBlockWithoutItem("prismograph", () -> new PrismographBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_GRAY)
            .strength(1.5F)
            .noOcclusion()
            .sound(SoundType.METAL)));
    public static final DeferredBlock<Block> BELLOW = registerBlock("bellow", () -> new BellowBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_GRAY)
            .requiresCorrectToolForDrops()
            .strength(1.5F, 6.0F)
            .noOcclusion()
            .sound(SoundType.NETHER_BRICKS))
    );

    // Pearlescent Expanse
    public static final DeferredBlock<Block> BEDAZZLED_END_STONE = registerBlock("bedazzled_end_stone",
            () -> new BedazzledEndStone(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SAND)
                    .strength(2.0F, 2.0F)
                    .sound(BeyondSoundTypes.END_STONE))
    );
    public static final DeferredBlock<Block> NACRE = registerBlock("nacre",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WARPED_NYLIUM)
                    .strength(1.0F, 2.0F)
                    .sound(BeyondSoundTypes.NACRE)) {

                @Override
                protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult) {
                    if (!stack.is(ItemTags.HOES)) return super.useItemOn(stack, state, level, pos, player, hand, hitResult);
                    return BlockUtils.useItemOn(stack, RAKED_NACRE.get().defaultBlockState(), level, pos, player, hand, hitResult);
                }
            }
    );
    public static final DeferredBlock<Block> RAKED_NACRE = registerBlock("raked_nacre",
            () -> new RakedNacreBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WARPED_NYLIUM)
                    .strength(1.0F, 2.0F)
                    .sound(BeyondSoundTypes.NACRE))
    );
    public static final DeferredBlock<Block> UNSTABLE_NACRE = registerBlock("unstable_nacre",
            () -> new NacreBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WARPED_HYPHAE)
                    .strength(1.5F, 2.0F)
                    .sound(BeyondSoundTypes.NACRE))
    );
    public static final DeferredBlock<Block> RICH_NACRE = registerBlock("rich_nacre",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.0F, 2.0F)
                    .sound(BeyondSoundTypes.NACRE)) {

                @Override
                protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult) {
                    if (!stack.is(ItemTags.HOES)) return super.useItemOn(stack, state, level, pos, player, hand, hitResult);
                    return BlockUtils.useItemOn(stack, RICH_RAKED_NACRE.get().defaultBlockState(), level, pos, player, hand, hitResult);
                }
            }
    );
    public static final DeferredBlock<Block> RICH_RAKED_NACRE = registerBlock("rich_raked_nacre",
            () -> new RakedNacreBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.0F, 2.0F)
                    .sound(BeyondSoundTypes.NACRE))
    );
    public static final DeferredBlock<Block> PALE_NACRE = registerBlock("pale_nacre",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SNOW)
                    .strength(1.0F, 2.0F)
                    .sound(BeyondSoundTypes.NACRE)) {

                @Override
                protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult) {
                    if (!stack.is(ItemTags.HOES)) return super.useItemOn(stack, state, level, pos, player, hand, hitResult);
                    return BlockUtils.useItemOn(stack, PALE_RAKED_NACRE.get().defaultBlockState(), level, pos, player, hand, hitResult);
                }
            }
    );
    public static final DeferredBlock<Block> PALE_RAKED_NACRE = registerBlock("pale_raked_nacre",
            () -> new RakedNacreBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SNOW)
                    .strength(2.0F, 2.0F)
                    .sound(BeyondSoundTypes.NACRE))
    );
    public static final DeferredBlock<Block> PEARL = registerBlock("pearl",
            () -> new WhistlingBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOL)
                    .strength(0.5F, 0.0F)
                    .sound(BeyondSoundTypes.PEARL)));
    public static final DeferredBlock<Block> PEARL_STAIRS = registerBlock("pearl_stairs", () -> new StairBlock(
            PEARL.get().defaultBlockState(),
            BlockBehaviour.Properties.ofFullCopy(PEARL.get())));
    public static final DeferredBlock<Block> PEARL_SLAB = registerBlock("pearl_slab", () -> new SlabBlock(
            BlockBehaviour.Properties.ofFullCopy(PEARL.get())));
    public static final DeferredBlock<Block> PEARL_WALL = registerBlock("pearl_wall", () -> new WallBlock(
            BlockBehaviour.Properties.ofFullCopy(PEARL.get())));

    public static final DeferredBlock<Block> PEARL_BRICKS = registerBlock("pearl_bricks",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOL)
                    .strength(0.6F, 0.1F)
                    .sound(BeyondSoundTypes.PEARL)));
    public static final DeferredBlock<Block> PEARL_BRICK_STAIRS = registerBlock("pearl_brick_stairs", () -> new StairBlock(
            PEARL_BRICKS.get().defaultBlockState(),
            BlockBehaviour.Properties.ofFullCopy(PEARL_BRICKS.get())));
    public static final DeferredBlock<Block> PEARL_BRICK_SLAB = registerBlock("pearl_brick_slab", () -> new SlabBlock(
            BlockBehaviour.Properties.ofFullCopy(PEARL_BRICKS.get())));
    public static final DeferredBlock<Block> PEARL_BRICK_WALL = registerBlock("pearl_brick_wall", () -> new WallBlock(
            BlockBehaviour.Properties.ofFullCopy(PEARL_BRICKS.get())));

    public static final DeferredBlock<Block> COBBLED_PEARL = registerBlock("cobbled_pearl",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOL)
                    .strength(0.6F, 0.1F)
                    .sound(BeyondSoundTypes.PEARL)));
    public static final DeferredBlock<Block> COBBLED_PEARL_BRICKS = registerBlock("cobbled_pearl_bricks",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOL)
                    .strength(0.6F, 0.1F)
                    .sound(BeyondSoundTypes.PEARL_HIGH)));
    public static final DeferredBlock<Block> COBBLED_PEARL_BRICK_STAIRS = registerBlock("cobbled_pearl_brick_stairs", () -> new StairBlock(
            COBBLED_PEARL_BRICKS.get().defaultBlockState(),
            BlockBehaviour.Properties.ofFullCopy(COBBLED_PEARL_BRICKS.get())));
    public static final DeferredBlock<Block> COBBLED_PEARL_BRICK_SLAB = registerBlock("cobbled_pearl_brick_slab", () -> new SlabBlock(
            BlockBehaviour.Properties.ofFullCopy(COBBLED_PEARL_BRICKS.get())));
    public static final DeferredBlock<Block> COBBLED_PEARL_BRICK_WALL = registerBlock("cobbled_pearl_brick_wall", () -> new WallBlock(
            BlockBehaviour.Properties.ofFullCopy(COBBLED_PEARL_BRICKS.get())));

    public static final DeferredBlock<Block> MIRROR = registerBlock("mirror",
            () -> new MirrorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOL)
                    .sound(BeyondSoundTypes.MIRROR_PEARL)
                    .strength(1.0F, 0.1F)
                    .noOcclusion()));
    public static final DeferredBlock<Block> ORNATE_MIRROR = registerBlock("ornate_mirror",
            () -> new MirrorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOL)
                    .sound(BeyondSoundTypes.MIRROR_PEARL)
                    .strength(1.0F, 0.1F)
                    .noOcclusion()));
    public static final DeferredBlock<Block> PEARL_CHIMES = registerBlock("pearl_chimes",
            () -> new PearlChimesBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOL)
                    .sound(BeyondSoundTypes.PEARL_HIGH)
                    .noCollission()
                    .strength(1.0F, 0.1F)
                    .noOcclusion()));

    //Chestral Hollows
    public static final DeferredBlock<Block> VILET = registerBlock("vilet",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.TERRACOTTA_MAGENTA)
                    .strength(0.3F, 0.0F)
                    .sound(SoundType.FUNGUS)));
    public static final DeferredBlock<Block> VILE_GROWTH = registerBlock("vile_growth",
            () -> new FloorGrowthBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.TERRACOTTA_MAGENTA)
                    .replaceable()
                    .noCollission()
                    .instabreak()
                    .sound(SoundType.CHERRY_SAPLING)
                    .offsetType(BlockBehaviour.OffsetType.XZ)
                    .pushReaction(PushReaction.DESTROY)
                    .strength(0.0F, 0.0F)
                    .sound(SoundType.FUNGUS)));
    public static final DeferredBlock<Block> PERKA_STALK = registerBlock("perka_stalk",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.TERRACOTTA_PURPLE)
                    .strength(1.5F, 0.3F)
                    .sound(SoundType.BONE_BLOCK)));
    public static final DeferredBlock<Block> PERKA_STALK_MOUTH = registerBlock("perka_stalk_mouth",
            () -> new PerkaStalkMouthBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.TERRACOTTA_PURPLE)
                    .strength(2F, 0.5F)
                    .sound(SoundType.BONE_BLOCK)));
    public static final DeferredBlock<Block> COIL_VERTEBRAE = registerBlock("coil_vertebrae",
            () -> new CoilVertebraeBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.TERRACOTTA_PURPLE)
                    .strength(2F, 0.5F)
                    .sound(SoundType.BONE_BLOCK)));

    @SuppressWarnings("unchecked")
    private static <T extends Block> DeferredBlock<T> registerBlockWithoutItem(String name, Supplier<? extends Block> block) {
        DeferredBlock<Block> toReturn = BLOCKS.register(name, block);
        return (DeferredBlock<T>) toReturn;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Block> DeferredBlock<T> registerBlock(String name, Supplier<? extends Block> block) {
        DeferredBlock<Block> toReturn = BLOCKS.register(name, block);
        CREATIVE_TAB_ITEMS.add(registerBlockItem(name, toReturn));
        return (DeferredBlock<T>) toReturn;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Block> DeferredBlock<T> registerBlock(String name, Supplier<? extends Block> block, Rarity rarity) {
        DeferredBlock<Block> toReturn = BLOCKS.register(name, block);
        CREATIVE_TAB_ITEMS.add(registerBlockItem(name, toReturn, rarity));
        return (DeferredBlock<T>) toReturn;
    }

    private static DeferredHolder<Item, BlockItem> registerBlockItem(String name, Supplier<? extends Block> block) {
        return BeyondItems.ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
    }

    private static DeferredHolder<Item, BlockItem> registerBlockItem(String name, Supplier<? extends Block> block, Rarity rarity) {
        return BeyondItems.ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties().rarity(rarity)));
    }
}
