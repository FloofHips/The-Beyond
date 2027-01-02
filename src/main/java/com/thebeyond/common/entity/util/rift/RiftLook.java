package com.thebeyond.common.entity.util.rift;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.thebeyond.TheBeyond;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.function.Function;

public record RiftLook(ResourceLocation palette, ResourceLocation interior) {

    private static final List<String> COMPUTED = List.of("islands", "plates", "nebula", "arches");
    private static final List<String> WITH_A_FILE = List.of("crystals", "tunnel", "rooms");

    public static final ResourceLocation DEFAULT_PALETTE = ours("entropy");
    public static final ResourceLocation DEFAULT_INTERIOR = ours("islands");

    public static final Codec<ResourceLocation> INTERIOR_CODEC = Codec.STRING.comapFlatMap(RiftLook::interior, ResourceLocation::toString);

    public static RiftLook of(final String palette, final String interior) {
        ResourceLocation colours = named(palette, ResourceLocation::read, DEFAULT_PALETTE);
        return new RiftLook(colours.withPath(name -> "textures/entity/rift/" + name + ".png"),
                named(interior, RiftLook::interior, DEFAULT_INTERIOR));
    }

    private static ResourceLocation named(final String name, final Function<String, DataResult<ResourceLocation>> reader,
                                          final ResourceLocation otherwise) {
        return name.isEmpty() ? otherwise : reader.apply(name)
                .resultOrPartial(problem -> TheBeyond.LOGGER.warn("[rift] {}, {} takes its place", problem, otherwise))
                .orElse(otherwise);
    }

    public int computedIndex() {
        return this.interior.getNamespace().equals(TheBeyond.MODID) ? COMPUTED.indexOf(this.interior.getPath()) : -1;
    }

    static DataResult<ResourceLocation> interior(final String name) {
        if (name.contains(":") && !name.startsWith(TheBeyond.MODID + ":")) {
            return ResourceLocation.read(name);
        }
        String ours = name.substring(name.indexOf(':') + 1);
        return COMPUTED.contains(ours) || WITH_A_FILE.contains(ours) ? DataResult.success(ours(ours))
                : DataResult.error(() -> "Unknown interior " + name + " (one of a pack needs its namespace)");
    }

    private static ResourceLocation ours(final String name) {
        return ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, name);
    }
}
