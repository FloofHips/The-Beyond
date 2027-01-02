package com.thebeyond.client.renderer;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.thebeyond.TheBeyond;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.util.GsonHelper;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The two rift shaders built around the file of an interior. They stay out of the game's list, so Veil never rewrites them. */
public record RiftPrograms(ShaderInstance place, ShaderInstance picture, @Nullable ResourceLocation image) {

    private static final FileToIdConverter FILES = new FileToIdConverter("shaders/include/rift", ".glsl");
    private static final FileToIdConverter IMAGES = new FileToIdConverter("shaders/include/rift", ".png");
    private static final int PNG_HEADER = 24;
    private static final Set<String> OF_THE_OTHERS = Set.of("Interior", "Sampler3", "Layers", "Distances", "Drifts");
    private static final Map<ResourceLocation, RiftPrograms> MADE = new HashMap<>();

    @Nullable
    static RiftPrograms of(final ResourceLocation interior) {
        return MADE.get(interior);
    }

    // some cards take seconds to compile one of these for the first time, so it happens while the game loads
    public static void reload(final ResourceManager packs) {
        MADE.values().forEach(RiftPrograms::close);
        MADE.clear();
        long start = System.nanoTime();
        FILES.listMatchingResources(packs).forEach((file, scene) -> {
            ResourceLocation interior = FILES.fileToId(file);
            RiftPrograms programs = make(packs, interior, scene.sourcePackId());
            if (programs != null) {
                MADE.put(interior, programs);
            }
        });
        TheBeyond.LOGGER.info("[rift] interiors with their own shader {}, ready in {} ms", MADE.keySet(), (System.nanoTime() - start) / 1000000L);
    }

    @Nullable
    private static RiftPrograms make(final ResourceManager packs, final ResourceLocation interior, final String pack) {
        ShaderInstance place = null;
        ResourceLocation image = IMAGES.idToFile(interior);
        Optional<Resource> picture = packs.getResource(image);
        boolean hasImage = picture.isPresent();
        try {
            if (hasImage) {
                load(image, picture.get());
            }
            place = build(packs, interior, "rendertype_rift_place", hasImage);
            return new RiftPrograms(place, build(packs, interior, "rendertype_rift_picture", hasImage), hasImage ? image : null);
        } catch (Exception | StackOverflowError e) {
            if (place != null) {
                place.close();
            }
            // a long block comment makes the reader of #moj_import overflow, and under Iris only the root cause tells why
            TheBeyond.LOGGER.error("[rift] could not compile the interior {} of {}: {}", interior, pack, ExceptionUtils.getRootCauseMessage(e));
            return null;
        }
    }

    private static void load(final ResourceLocation image, final Resource file) throws IOException {
        TextureManager textures = Minecraft.getInstance().getTextureManager();
        AbstractTexture missing = MissingTextureAtlasSprite.getTexture();
        textures.getTexture(image);
        try (InputStream start = file.open()) {
            // an empty file can pass for the picture read before it, and only the second call gives the missing texture
            if (start.readNBytes(PNG_HEADER).length < PNG_HEADER || textures.getTexture(image, missing) == missing) {
                throw new IOException(image + " of " + file.sourcePackId() + " is no picture");
            }
        }
    }

    private static ShaderInstance build(final ResourceManager packs, final ResourceLocation interior, final String shader,
                                        final boolean hasImage) throws IOException {
        ResourceLocation ours = ours("shaders/core/" + shader);
        ResourceLocation name = interior.withPrefix(shader + "/");
        ResourceLocation own = name.withPrefix("shaders/core/");
        Resource json = packs.getResourceOrThrow(ours.withSuffix(".json"));
        JsonObject plan;
        try (Reader reader = json.openAsReader()) {
            plan = GsonHelper.parse(reader);
        }
        plan.addProperty("fragment", name.toString());
        for (String inputs : List.of("samplers", "uniforms")) {
            GsonHelper.getAsJsonArray(plan, inputs).asList().removeIf(input -> {
                String called = GsonHelper.getAsString(input.getAsJsonObject(), "name");
                return OF_THE_OTHERS.contains(called) && !(hasImage && called.equals("Sampler3"));
            });
        }
        String scene = "#moj_import <" + interior.withPath(path -> "rift/" + path + ".glsl") + ">\n"
                + "#moj_import <the_beyond:rift_scene.glsl>\n";
        Map<ResourceLocation, Resource> changed = Map.of(
                own.withSuffix(".json"), text(json, plan.toString()),
                own.withSuffix(".fsh"), packs.getResourceOrThrow(ours.withSuffix(".fsh")),
                ours("shaders/include/rift_interiors.glsl"), text(json, scene));
        ResourceProvider both = file -> Optional.ofNullable(changed.get(file)).or(() -> packs.getResource(file));
        ShaderInstance made = new ShaderInstance(both, name, DefaultVertexFormat.POSITION);
        // the game only warns about a program that does not link, and it would draw nothing
        if (GlStateManager.glGetProgrami(made.getId(), GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            made.close();
            throw new IOException(name + " does not link");
        }
        if (!hasImage && GlStateManager._glGetUniformLocation(made.getId(), "Sampler3") != -1) {
            made.close();
            throw new IOException("it reads Sampler3, and " + IMAGES.idToFile(interior) + " is missing");
        }
        return made;
    }

    private static Resource text(final Resource like, final String text) {
        return new Resource(like.source(), () -> IOUtils.toInputStream(text, StandardCharsets.UTF_8));
    }

    private static ResourceLocation ours(final String path) {
        return ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, path);
    }

    private void close() {
        this.place.close();
        this.picture.close();
    }
}
