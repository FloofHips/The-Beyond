package com.thebeyond.common.entity.util.rift;

import com.google.common.collect.Maps;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.thebeyond.common.data.BeyondDataMapTypes;
import com.thebeyond.common.registry.BeyondEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/** How often a rift opens and how it looks. What a biome sets replaces the general rule, and its id counts before its tags. */
public record RiftChances(Lists everywhere, Map<ResourceLocation, List<ResourceLocation>> interiorPalettes,
                          Map<ExtraCodecs.TagOrElementLocation, Lists> biomes) {

    public static final Codec<RiftChances> CODEC = RecordCodecBuilder.<RiftChances>create(i -> i.group(
            Lists.CODEC.forGetter(RiftChances::everywhere),
            Codec.unboundedMap(RiftLook.INTERIOR_CODEC, ResourceLocation.CODEC.listOf())
                    .optionalFieldOf("interior_palettes", Map.of()).forGetter(RiftChances::interiorPalettes),
            Codec.unboundedMap(ExtraCodecs.TAG_OR_ELEMENT_ID, Lists.CODEC.codec().validate(lists -> filled(lists, lists.isEmpty())))
                    .optionalFieldOf("biomes", Map.of()).forGetter(RiftChances::biomes)
    ).apply(i, RiftChances::new)).validate(chances -> filled(chances,
            chances.everywhere.isEmpty() && chances.interiorPalettes.isEmpty() && chances.biomes.isEmpty()));

    private static final RiftChances NONE = new RiftChances(new Lists(Map.of(), Map.of(), Map.of()), Map.of(), Map.of());

    public enum Weather implements StringRepresentable {
        CLEAR(1.5F),
        RAIN(4.5F),
        THUNDER(6.0F);

        private static final Codec<Weather> CODEC = StringRepresentable.fromEnum(Weather::values);

        private final float perHour;

        Weather(final float perHour) {
            this.perHour = perHour;
        }

        private static Weather of(final Level level) {
            return level.isThundering() ? THUNDER : level.isRaining() ? RAIN : CLEAR;
        }

        @Override
        public String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }

    public record Lists(Map<Weather, Float> perHour, Map<ResourceLocation, Float> palettes, Map<ResourceLocation, Float> interiors) {

        private static final MapCodec<Lists> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                numbers("per_hour", Weather.CODEC).forGetter(Lists::perHour),
                numbers("palettes", ResourceLocation.CODEC).forGetter(Lists::palettes),
                numbers("interiors", RiftLook.INTERIOR_CODEC).forGetter(Lists::interiors)
        ).apply(i, Lists::new));

        private static <T> MapCodec<Map<T, Float>> numbers(final String name, final Codec<T> key) {
            return Codec.unboundedMap(key, Codec.floatRange(0.0F, 1000.0F)).optionalFieldOf(name, Map.of());
        }

        private boolean isEmpty() {
            return this.perHour.isEmpty() && this.palettes.isEmpty() && this.interiors.isEmpty();
        }

        private Lists with(final Lists later) {
            return new Lists(joined(this.perHour, later.perHour), joined(this.palettes, later.palettes),
                    joined(this.interiors, later.interiors));
        }

        private static <K, V> Map<K, V> joined(final Map<K, V> first, final Map<K, V> later) {
            Map<K, V> all = new LinkedHashMap<>(first);
            all.putAll(later);
            return all;
        }
    }

    private static <T> DataResult<T> filled(final T value, final boolean empty) {
        return empty ? DataResult.error(() -> "No per_hour, palettes or interiors") : DataResult.success(value);
    }

    public RiftChances with(final RiftChances later) {
        // the later file goes first, or a tag it names would lose to a tag of the pack below
        Map<ExtraCodecs.TagOrElementLocation, Lists> all = new LinkedHashMap<>(later.biomes);
        this.biomes.forEach((biome, lists) -> all.merge(biome, lists, (own, earlier) -> earlier.with(own)));
        return new RiftChances(this.everywhere.with(later.everywhere), Lists.joined(this.interiorPalettes, later.interiorPalettes), all);
    }

    public static ResourceLocation drawPalette(final Entity rift, final String interior) {
        RiftChances chances = current();
        Set<ResourceLocation> interiors = interior.isEmpty()
                ? chances.offered(rift, Lists::interiors, RiftLook.DEFAULT_INTERIOR).keySet()
                : Set.of(RiftLook.interior(interior).result().orElse(RiftLook.DEFAULT_INTERIOR));
        Map<ResourceLocation, Float> palettes = chances.offered(rift, Lists::palettes, RiftLook.DEFAULT_PALETTE);
        return draw(Maps.filterKeys(palettes, colours -> interiors.stream().anyMatch(place -> chances.accepts(place, colours))),
                rift.getRandom())
                .or(() -> interiors.stream().flatMap(place -> chances.palettesOf(place).stream()).findFirst())
                .orElse(RiftLook.DEFAULT_PALETTE);
    }

    public static ResourceLocation drawInterior(final Entity rift, final String palette) {
        RiftChances chances = current();
        ResourceLocation colours = ResourceLocation.read(palette).result().orElse(RiftLook.DEFAULT_PALETTE);
        Map<ResourceLocation, Float> interiors = chances.offered(rift, Lists::interiors, RiftLook.DEFAULT_INTERIOR);
        return draw(Maps.filterKeys(interiors, place -> chances.accepts(place, colours)), rift.getRandom())
                .orElse(RiftLook.DEFAULT_INTERIOR);
    }

    public static float perHour(final Level level, final BlockPos spot) {
        Weather weather = Weather.of(level);
        return current().in(level.getBiome(spot)).map(lists -> lists.perHour.get(weather)).filter(Objects::nonNull).findFirst()
                .orElse(weather.perHour);
    }

    private static RiftChances current() {
        return Objects.requireNonNullElse(BeyondEntityTypes.RIFT.getData(BeyondDataMapTypes.RIFT_CHANCES), NONE);
    }

    private Map<ResourceLocation, Float> offered(final Entity rift, final Function<Lists, Map<ResourceLocation, Float>> list,
                                                 final ResourceLocation otherwise) {
        Map<ResourceLocation, Float> weights = this.in(rift.level().getBiome(rift.blockPosition())).map(list)
                .filter(found -> !found.isEmpty()).findFirst().orElse(Map.of());
        Map<ResourceLocation, Float> drawn = Maps.filterValues(weights, weight -> weight > 0.0F);
        return drawn.isEmpty() ? Map.of(otherwise, 1.0F) : drawn;
    }

    private List<ResourceLocation> palettesOf(final ResourceLocation interior) {
        return this.interiorPalettes.getOrDefault(interior, List.of());
    }

    private boolean accepts(final ResourceLocation interior, final ResourceLocation palette) {
        List<ResourceLocation> only = this.palettesOf(interior);
        return only.isEmpty() || only.contains(palette);
    }

    private Stream<Lists> in(final Holder<Biome> biome) {
        Stream<Lists> own = this.biomes.entrySet().stream().filter(entry -> isNamed(biome, entry.getKey()))
                .sorted(Comparator.comparing(entry -> entry.getKey().tag())).map(Map.Entry::getValue);
        return Stream.concat(own, Stream.of(this.everywhere));
    }

    private static <T> Optional<T> draw(final Map<T, Float> weights, final RandomSource random) {
        double left = random.nextDouble() * weights.values().stream().mapToDouble(Float::doubleValue).sum();
        for (Map.Entry<T, Float> entry : weights.entrySet()) {
            left -= entry.getValue();
            if (left < 0.0D) {
                return Optional.of(entry.getKey());
            }
        }
        return Optional.empty();
    }

    private static boolean isNamed(final Holder<Biome> biome, final ExtraCodecs.TagOrElementLocation name) {
        return name.tag() ? biome.is(TagKey.create(Registries.BIOME, name.id())) : biome.is(name.id());
    }
}
