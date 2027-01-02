package com.thebeyond.data.tags;

import com.thebeyond.TheBeyond;
import com.thebeyond.common.registry.BeyondBlocks;
import com.thebeyond.common.registry.BeyondTags;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.data.BlockTagsProvider;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

public class BeyondBlockTags extends BlockTagsProvider {
    public BeyondBlockTags(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider, @Nullable ExistingFileHelper existingFileHelper) {
        super(output, lookupProvider, TheBeyond.MODID, existingFileHelper);
    }

    @Override
    protected void addTags(HolderLookup.Provider provider) {

        tag(BeyondTags.OBIROOT_BLOCKS)
                .add(BeyondBlocks.OBIROOT.get())
                .add(BeyondBlocks.PEEPING_OBIROOT.get())
                .add(BeyondBlocks.OBIROOT_ARM.get());

        tag(BlockTags.SWORD_EFFICIENT)
                .add(BeyondBlocks.BLINDING_THORN.get())
                .add(BeyondBlocks.BLEEDING_THORN.get())
                .add(BeyondBlocks.COIL_VERTEBRAE.get());

        tag(BeyondTags.BRITTLE_METAL_BLOCKS)
                .add(BeyondBlocks.BRITTLE_METAL.get())
                .add(BeyondBlocks.BRITTLE_METAL_BLOCK.get())
                .add(BeyondBlocks.BRITTLE_METAL_SLAB.get())
                .add(BeyondBlocks.BRITTLE_METAL_STAIRS.get())
                .add(BeyondBlocks.BRITTLE_METAL_DOOR.get());

        tag(BeyondTags.PEARL_BLOCKS)
                .add(BeyondBlocks.PEARL.get())
                .add(BeyondBlocks.PEARL_SLAB.get())
                .add(BeyondBlocks.PEARL_STAIRS.get())
                .add(BeyondBlocks.PEARL_WALL.get())
                .add(BeyondBlocks.PEARL_BRICKS.get())
                .add(BeyondBlocks.PEARL_BRICK_SLAB.get())
                .add(BeyondBlocks.PEARL_BRICK_STAIRS.get())
                .add(BeyondBlocks.PEARL_BRICK_WALL.get())
                .add(BeyondBlocks.COBBLED_PEARL.get())
                .add(BeyondBlocks.COBBLED_PEARL_BRICKS.get())
                .add(BeyondBlocks.COBBLED_PEARL_BRICK_SLAB.get())
                .add(BeyondBlocks.COBBLED_PEARL_BRICK_STAIRS.get())
                .add(BeyondBlocks.COBBLED_PEARL_BRICK_WALL.get());

        tag(BeyondTags.NACRE)
                .add(BeyondBlocks.NACRE.get())
                .add(BeyondBlocks.RAKED_NACRE.get())
                .add(BeyondBlocks.RICH_NACRE.get())
                .add(BeyondBlocks.RICH_RAKED_NACRE.get())
                .add(BeyondBlocks.PALE_NACRE.get())
                .add(BeyondBlocks.PALE_RAKED_NACRE.get())
                .add(BeyondBlocks.UNSTABLE_NACRE.get());

        tag(BlockTags.WALLS)
                .add(BeyondBlocks.PEARL_BRICK_WALL.get())
                .add(BeyondBlocks.PEARL_WALL.get())
                .add(BeyondBlocks.PORTELAIN_WALL.get())
                .add(BeyondBlocks.COBBLED_PEARL_BRICK_WALL.get());

        tag(BeyondTags.PORTELAIN_BLOCKS)
                .add(BeyondBlocks.PORTELAIN.get())
                .add(BeyondBlocks.PORTELAIN_DOOR.get())
                .add(BeyondBlocks.PORTELAIN_TILES.get())
                .add(BeyondBlocks.PORTELAIN_MOSAIC.get())
                .add(BeyondBlocks.PORTELAIN_PILLAR.get())
                .add(BeyondBlocks.PORTELAIN_SLAB.get())
                .add(BeyondBlocks.PORTELAIN_STAIRS.get())
                .add(BeyondBlocks.PORTELAIN_WALL.get())
                .add(BeyondBlocks.GUSTER.get())
                .add(BeyondBlocks.AMPHORA.get());

        tag(BlockTags.PLANKS).add(BeyondBlocks.XYLEM.get());

        tag(BlockTags.MINEABLE_WITH_AXE)
                .add(BeyondBlocks.XYLEM.get())
                .add(BeyondBlocks.PERKA_STALK.get())
                .add(BeyondBlocks.PERKA_STALK_MOUTH.get())
                .add(BeyondBlocks.BLEEDING_THORN.get())
                .add(BeyondBlocks.BLINDING_THORN.get())
                .add(BeyondBlocks.XYLEM.get())
                .addTag(BeyondTags.OBIROOT_BLOCKS);

        tag(BlockTags.MINEABLE_WITH_PICKAXE)
                .add(BeyondBlocks.ENGRAVED_END_STONE.get())
                .add(BeyondBlocks.BEDAZZLED_END_STONE.get())
                .add(BeyondBlocks.PLATE_BLOCK.get())
                .add(BeyondBlocks.PLATED_END_STONE.get())
                .add(BeyondBlocks.POLAR_PILLAR.get())
                .add(BeyondBlocks.POLAR_BULB.get())
                .add(BeyondBlocks.MAGNOLILLY.get())
                .add(BeyondBlocks.POLAR_ANTENNA.get())
                .add(BeyondBlocks.VOID_CRYSTAL.get())
                .add(BeyondBlocks.ENADRAKE_FLARE.get())
                .add(BeyondBlocks.REFUGE.get())
                .add(BeyondBlocks.ENADRAKE_HUT.get())
                .addTag(BeyondTags.PORTELAIN_BLOCKS)
                .addTag(BeyondTags.PEARL_BLOCKS)
                .addTag(BeyondTags.BRITTLE_METAL_BLOCKS)
                .add(BeyondBlocks.MOLTEN_METAL.get())
                .add(BeyondBlocks.PROJECTOR.get())
                .add(BeyondBlocks.PRISMOGRAPH.get())
                .add(BeyondBlocks.MIRROR.get())
                .add(BeyondBlocks.PEARL_CHIMES.get())
                .add(BeyondBlocks.ORNATE_MIRROR.get())
                .add(BeyondBlocks.GAUSSANITE.get())
                .add(BeyondBlocks.GAUSS_VENT.get())
                .add(BeyondBlocks.BEDAZZLED_END_STONE.get())
                .add(BeyondBlocks.AMPHORA.get())
                .add(BeyondBlocks.ORG_TUBE.get())
                .add(BeyondBlocks.ORG_ROOT.get())
                .add(BeyondBlocks.ORG_NUCLEUS.get())
                .add(BeyondBlocks.ORG_BULB.get());

        tag(BlockTags.MINEABLE_WITH_HOE)
                .addTag(BeyondTags.NACRE)
                .add(BeyondBlocks.VILET.get())
                .add(BeyondBlocks.ZYMOTE.get());

        tag(BlockTags.MINEABLE_WITH_SHOVEL)
                .add(BeyondBlocks.SOOT_BLOCK.get())
                .addTag(BeyondTags.NACRE);

        tag(BlockTags.SWORD_EFFICIENT)
                .add(BeyondBlocks.POLAR_ANTENNA.get())
                .add(BeyondBlocks.AMPHORA.get());

        tag(BlockTags.INCORRECT_FOR_WOODEN_TOOL)
                .addTag(BeyondTags.PEARL_BLOCKS)
                .add(BeyondBlocks.ENADRAKE_HUT.get())
                .add(BeyondBlocks.VOID_CRYSTAL.get());

        tag(BlockTags.INCORRECT_FOR_STONE_TOOL)
                .add(BeyondBlocks.ENADRAKE_HUT.get());

        tag(BlockTags.DRAGON_IMMUNE)
                .addTag(BeyondTags.PORTELAIN_BLOCKS)
                .add(Blocks.END_STONE_BRICKS);

        tag(BlockTags.DRAGON_TRANSPARENT)
                .addTag(BeyondTags.PORTELAIN_BLOCKS)
                .add(BeyondBlocks.RIFT_LIGHT.get())
                .add(Blocks.END_STONE_BRICKS);

        tag(BlockTags.WITHER_IMMUNE)
                .add(BeyondBlocks.RIFT_LIGHT.get());

        tag(BeyondTags.METAL_BLOCKS)
                .add(BeyondBlocks.PLATE_BLOCK.get())
                .add(BeyondBlocks.MOLTEN_METAL.get())
                .add(BeyondBlocks.RICH_NACRE.get())
                .add(BeyondBlocks.RICH_RAKED_NACRE.get())
                .add(BeyondBlocks.PLATED_END_STONE.get())
                .add(BeyondBlocks.POLAR_PILLAR.get())
                .add(BeyondBlocks.POLAR_BULB.get())
                .add(BeyondBlocks.MAGNOLILLY.get())
                .add(BeyondBlocks.POLAR_ANTENNA.get())
                .addTags(Tags.Blocks.ORES_IRON)
                .addTag(Tags.Blocks.STORAGE_BLOCKS_IRON)
                .addTag(Tags.Blocks.STORAGE_BLOCKS_RAW_IRON)
                .addTags(Tags.Blocks.ORES_GOLD)
                .addTag(Tags.Blocks.STORAGE_BLOCKS_GOLD)
                .addTag(Tags.Blocks.STORAGE_BLOCKS_RAW_GOLD)
                .addTags(Tags.Blocks.ORES_COPPER)
                .addTag(Tags.Blocks.STORAGE_BLOCKS_COPPER)
                .addTag(Tags.Blocks.STORAGE_BLOCKS_RAW_COPPER)
                .addTag(Tags.Blocks.ORES_NETHERITE_SCRAP)
                .addTag(BeyondTags.BRITTLE_METAL_BLOCKS)
                .add(Blocks.NETHERITE_BLOCK)
                .add(Blocks.CAULDRON)
                .add(Blocks.WATER_CAULDRON)
                .add(Blocks.LAVA_CAULDRON)
                .add(Blocks.POWDER_SNOW_CAULDRON)
                .add(Blocks.IRON_BARS)
                .add(Blocks.IRON_DOOR)
                .add(Blocks.IRON_TRAPDOOR)
                .add(Blocks.CHAIN)
                .add(Blocks.ANVIL)
                .add(Blocks.CHIPPED_ANVIL)
                .add(Blocks.DAMAGED_ANVIL)
                .add(Blocks.HOPPER)
                .add(Blocks.RAIL)
                .add(Blocks.POWERED_RAIL)
                .add(Blocks.DETECTOR_RAIL)
                .add(Blocks.ACTIVATOR_RAIL)
                .add(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE)
                .add(Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE)
                .add(Blocks.LANTERN)
                .add(Blocks.SOUL_LANTERN)
                .add(Blocks.LODESTONE)
                .add(Blocks.HEAVY_CORE)
                .add(Blocks.SPAWNER)
                .add(Blocks.TRIAL_SPAWNER)
                .add(Blocks.VAULT)
                .add(Blocks.CRAFTER)
                .add(Blocks.BLAST_FURNACE)
                .add(Blocks.SMITHING_TABLE)
                .add(Blocks.STONECUTTER)
                .add(Blocks.PISTON)
                .add(Blocks.STICKY_PISTON)
                .add(Blocks.PISTON_HEAD)
                .add(Blocks.TRIPWIRE_HOOK)
                .add(Blocks.LIGHTNING_ROD)
                .add(Blocks.BELL)
                .add(Blocks.GILDED_BLACKSTONE)
                .add(Blocks.CHISELED_COPPER)
                .add(Blocks.CUT_COPPER)
                .add(Blocks.CUT_COPPER_SLAB)
                .add(Blocks.CUT_COPPER_STAIRS)
                .add(Blocks.COPPER_BULB)
                .add(Blocks.COPPER_GRATE)
                .add(Blocks.COPPER_DOOR)
                .add(Blocks.COPPER_TRAPDOOR)
                .add(Blocks.EXPOSED_COPPER)
                .add(Blocks.EXPOSED_CHISELED_COPPER)
                .add(Blocks.EXPOSED_CUT_COPPER)
                .add(Blocks.EXPOSED_CUT_COPPER_SLAB)
                .add(Blocks.EXPOSED_CUT_COPPER_STAIRS)
                .add(Blocks.EXPOSED_COPPER_BULB)
                .add(Blocks.EXPOSED_COPPER_GRATE)
                .add(Blocks.EXPOSED_COPPER_DOOR)
                .add(Blocks.EXPOSED_COPPER_TRAPDOOR)
                .add(Blocks.OXIDIZED_COPPER)
                .add(Blocks.OXIDIZED_CHISELED_COPPER)
                .add(Blocks.OXIDIZED_CUT_COPPER)
                .add(Blocks.OXIDIZED_CUT_COPPER_SLAB)
                .add(Blocks.OXIDIZED_CUT_COPPER_STAIRS)
                .add(Blocks.OXIDIZED_COPPER_BULB)
                .add(Blocks.OXIDIZED_COPPER_GRATE)
                .add(Blocks.OXIDIZED_COPPER_DOOR)
                .add(Blocks.OXIDIZED_COPPER_TRAPDOOR)
                .add(Blocks.WEATHERED_COPPER)
                .add(Blocks.WEATHERED_CHISELED_COPPER)
                .add(Blocks.WEATHERED_CUT_COPPER)
                .add(Blocks.WEATHERED_CUT_COPPER_SLAB)
                .add(Blocks.WEATHERED_CUT_COPPER_STAIRS)
                .add(Blocks.WEATHERED_COPPER_BULB)
                .add(Blocks.WEATHERED_COPPER_GRATE)
                .add(Blocks.WEATHERED_COPPER_DOOR)
                .add(Blocks.WEATHERED_COPPER_TRAPDOOR)
                .add(Blocks.WAXED_COPPER_BLOCK)
                .add(Blocks.WAXED_CHISELED_COPPER)
                .add(Blocks.WAXED_CUT_COPPER)
                .add(Blocks.WAXED_CUT_COPPER_SLAB)
                .add(Blocks.WAXED_CUT_COPPER_STAIRS)
                .add(Blocks.WAXED_COPPER_BULB)
                .add(Blocks.WAXED_COPPER_GRATE)
                .add(Blocks.WAXED_COPPER_DOOR)
                .add(Blocks.WAXED_COPPER_TRAPDOOR)
                .add(Blocks.WAXED_EXPOSED_COPPER)
                .add(Blocks.WAXED_EXPOSED_CHISELED_COPPER)
                .add(Blocks.WAXED_EXPOSED_CUT_COPPER)
                .add(Blocks.WAXED_EXPOSED_CUT_COPPER_SLAB)
                .add(Blocks.WAXED_EXPOSED_CUT_COPPER_STAIRS)
                .add(Blocks.WAXED_EXPOSED_COPPER_BULB)
                .add(Blocks.WAXED_EXPOSED_COPPER_GRATE)
                .add(Blocks.WAXED_EXPOSED_COPPER_DOOR)
                .add(Blocks.WAXED_EXPOSED_COPPER_TRAPDOOR)
                .add(Blocks.WAXED_OXIDIZED_COPPER)
                .add(Blocks.WAXED_OXIDIZED_CHISELED_COPPER)
                .add(Blocks.WAXED_OXIDIZED_CUT_COPPER)
                .add(Blocks.WAXED_OXIDIZED_CUT_COPPER_SLAB)
                .add(Blocks.WAXED_OXIDIZED_CUT_COPPER_STAIRS)
                .add(Blocks.WAXED_OXIDIZED_COPPER_BULB)
                .add(Blocks.WAXED_OXIDIZED_COPPER_GRATE)
                .add(Blocks.WAXED_OXIDIZED_COPPER_DOOR)
                .add(Blocks.WAXED_OXIDIZED_COPPER_TRAPDOOR)
                .add(Blocks.WAXED_WEATHERED_COPPER)
                .add(Blocks.WAXED_WEATHERED_CHISELED_COPPER)
                .add(Blocks.WAXED_WEATHERED_CUT_COPPER)
                .add(Blocks.WAXED_WEATHERED_CUT_COPPER_SLAB)
                .add(Blocks.WAXED_WEATHERED_CUT_COPPER_STAIRS)
                .add(Blocks.WAXED_WEATHERED_COPPER_BULB)
                .add(Blocks.WAXED_WEATHERED_COPPER_GRATE)
                .add(Blocks.WAXED_WEATHERED_COPPER_DOOR)
                .add(Blocks.WAXED_WEATHERED_COPPER_TRAPDOOR)
                .add(BeyondBlocks.VOID_CRYSTAL.get());
    }
}
