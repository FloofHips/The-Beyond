package com.thebeyond.common.registry;

import com.mojang.serialization.Codec;
import com.thebeyond.TheBeyond;
import com.thebeyond.common.awareness.PlayerAwareness;
import com.thebeyond.common.worldgen.GellidLakeFill;
import com.thebeyond.common.worldgen.OrganicBlight;
import com.thebeyond.common.worldgen.OrganicSurface;
import com.thebeyond.common.worldgen.OrganicTissue;
import com.thebeyond.util.RefugeChunkData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.List;
import java.util.Map;

public class BeyondAttachments {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TheBeyond.MODID);

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<RefugeChunkData>> REFUGE_DATA = ATTACHMENT_TYPES.register("refuge_data",
            () -> AttachmentType.serializable(RefugeChunkData::new).build());

    /** Gellid lake cells a chunk keeps until it and its neighbours are complete. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<GellidLakeFill.Held>> HELD_LAKE = ATTACHMENT_TYPES.register("held_lake",
            () -> AttachmentType.serializable(GellidLakeFill.Held::new).build());

    /** Quarts a chunk turns into the corruption biome once it is full. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<OrganicBlight.Mask>> ORG_BLIGHT = ATTACHMENT_TYPES.register("org_blight",
            () -> AttachmentType.serializable(OrganicBlight.Mask::new).build());

    /** Original ground blocks the corruption swapped, kept for the purification to give back. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<OrganicSurface.Kept>> ORG_SURFACE = ATTACHMENT_TYPES.register("org_surface",
            () -> AttachmentType.serializable(OrganicSurface.Kept::new).build());

    /** Each network block the painter placed, with its bulb and the rock a root replaced. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<OrganicTissue.Held>> ORG_TISSUE = ATTACHMENT_TYPES.register("org_tissue",
            () -> AttachmentType.serializable(OrganicTissue.Held::new).build());

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Map<ResourceLocation, List<BoundingBox>>>> DROPPED_STARTS = ATTACHMENT_TYPES.register("dropped_starts",
            () -> AttachmentType.<Map<ResourceLocation, List<BoundingBox>>>builder(() -> Map.of())
                    .serialize(Codec.unboundedMap(ResourceLocation.CODEC, BoundingBox.CODEC.listOf())).build());

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<PlayerAwareness>> PLAYER_AWARENESS = ATTACHMENT_TYPES.register("player_awareness",
            () -> AttachmentType.serializable(PlayerAwareness::new).copyOnDeath().build());
}
