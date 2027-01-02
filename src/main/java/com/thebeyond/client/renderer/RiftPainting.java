package com.thebeyond.client.renderer;

import com.google.gson.JsonParseException;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.thebeyond.TheBeyond;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** An interior made of pictures at several distances. With no rift_interior section they are square and the last is a sky. */
record RiftPainting(ResourceLocation image, int layers, float[] distances, float[] drift) {

    private static final int MOST_LAYERS = 4;

    private record Layers(List<Float> distances, List<Float> drift) {

        private static final MetadataSectionType<Layers> SECTION = MetadataSectionType.fromCodec("rift_interior",
                RecordCodecBuilder.create(i -> i.group(
                        Codec.floatRange(0.0F, 1000.0F).listOf(1, MOST_LAYERS).fieldOf("distances").forGetter(Layers::distances),
                        Codec.FLOAT.listOf(0, MOST_LAYERS).optionalFieldOf("drift", List.of()).forGetter(Layers::drift)
                ).apply(i, Layers::new)));

        private static Layers inSquares(final NativeImage picture) {
            int count = Mth.clamp(picture.getHeight() / picture.getWidth(), 1, MOST_LAYERS);
            return new Layers(List.of(5.0F, 12.0F, 19.0F, 0.0F).subList(MOST_LAYERS - count, MOST_LAYERS), List.of());
        }
    }

    @Nullable
    static RiftPainting find(final ResourceLocation interior) {
        ResourceLocation image = interior.withPath(name -> "textures/entity/rift/interior/" + name + ".png");
        Resource resource = Minecraft.getInstance().getResourceManager().getResource(image).orElse(null);
        if (resource == null) {
            return null;
        }
        try (InputStream png = resource.open(); NativeImage picture = NativeImage.read(png)) {
            Layers square = Layers.inSquares(picture);
            Layers layers = resource.metadata().getSection(Layers.SECTION).orElse(square);
            return new RiftPainting(image, layers.distances.size(), each(layers.distances), each(layers.drift));
        } catch (IOException | JsonParseException e) {
            TheBeyond.LOGGER.error("[rift] could not read the painting {}", image, e);
            return null;
        }
    }

    private static float[] each(final List<Float> values) {
        float[] all = new float[MOST_LAYERS];
        for (int i = 0; i < values.size(); i++) {
            all[i] = values.get(i);
        }
        return all;
    }

    void show(final ShaderInstance shader) {
        RenderSystem.setShaderTexture(3, this.image);
        shader.safeGetUniform("Layers").set(this.layers);
        shader.safeGetUniform("Distances").set(this.distances);
        shader.safeGetUniform("Drifts").set(this.drift);
    }
}
