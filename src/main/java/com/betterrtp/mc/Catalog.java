package com.betterrtp.mc;

import com.betterrtp.core.Destination;
import com.betterrtp.core.Icons;
import com.betterrtp.core.ModIcons;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Catalog {
    private static final Logger LOGGER = LoggerFactory.getLogger(Catalog.class);
    private static final Comparator<Destination> ORDER =
            Comparator.comparing(Destination::name).thenComparing(Destination::id);
    // Cached values must never reference their level, or the weak key could not be collected.
    private static final Map<ServerLevel, Map<Destination.Kind, List<Destination>>> CACHE = new WeakHashMap<>();
    // Present while a server runs.
    private static ModIcons icons;

    private Catalog() {}

    public static synchronized List<Destination> entries(ServerLevel world, Destination.Kind kind) {
        return CACHE.computeIfAbsent(world, level -> new EnumMap<>(Destination.Kind.class))
                .computeIfAbsent(kind, requested -> build(world, requested));
    }

    /** Resolves every icon up front; runs on server start and after a datapack or config reload. */
    public static synchronized void reload(MinecraftServer server, Map<String, String> iconOverrides) {
        CACHE.clear();
        icons = new ModIcons(iconOverrides, itemIds(), creativeTabs());
        RegistryAccess registries = server.registryAccess();
        registries.registryOrThrow(Registries.BIOME).holders()
                .forEach(biome -> biome(biome, biome.key().location().toString()));
        registries.registryOrThrow(Registries.STRUCTURE).holders()
                .forEach(structure -> destination(
                        Destination.Kind.STRUCTURE, structure.key().location().toString(), Set.of()));
        LOGGER.info("Resolved biome and structure menu icons: {}", icons.summary());
    }

    public static synchronized void clear() {
        CACHE.clear();
        icons = null;
    }

    private static List<String> itemIds() {
        return BuiltInRegistries.ITEM.keySet().stream().map(ResourceLocation::toString).toList();
    }

    private static List<ModIcons.Tab> creativeTabs() {
        return BuiltInRegistries.CREATIVE_MODE_TAB.holders()
                .map(tab -> new ModIcons.Tab(tab.key().location().toString(),
                        () -> BuiltInRegistries.ITEM.getKey(tab.value().getIconItem().getItem()).toString()))
                .toList();
    }

    private static List<Destination> build(ServerLevel world, Destination.Kind kind) {
        return switch (kind) {
            case RANDOM -> List.of(Destination.random());
            case BIOME -> biomes(world);
            case STRUCTURE -> structures(world);
        };
    }

    private static List<Destination> biomes(ServerLevel world) {
        return possibleBiomes(world).stream()
                .flatMap(biome -> biome.unwrapKey().stream()
                        .map(key -> biome(biome, key.location().toString())))
                .sorted(ORDER)
                .toList();
    }

    private static List<Destination> structures(ServerLevel world) {
        if (!world.structureManager().shouldGenerateStructures()) return List.of();
        Set<Holder<Biome>> possible = possibleBiomes(world);
        return world.getChunkSource().getGeneratorState().possibleStructureSets().stream()
                .flatMap(set -> set.value().structures().stream())
                .map(StructureSet.StructureSelectionEntry::structure)
                .distinct()
                .flatMap(structure -> structure(structure, possible))
                .sorted(ORDER)
                .toList();
    }

    private static Set<Holder<Biome>> possibleBiomes(ServerLevel world) {
        return world.getChunkSource().getGenerator().getBiomeSource().possibleBiomes();
    }

    private static Destination biome(Holder<Biome> biome, String id) {
        Set<String> tags = registryTags(biome);
        tags.addAll(themes(biome, id, tags));
        return destination(Destination.Kind.BIOME, id, tags);
    }

    private static Stream<Destination> structure(Holder<Structure> structure, Set<Holder<Biome>> possible) {
        List<Holder<Biome>> biomes = structure.value().biomes().stream().filter(possible::contains).toList();
        if (biomes.isEmpty()) return Stream.empty();
        return structure.unwrapKey().stream().map(key -> {
            String id = key.location().toString();
            // A structure only takes a theme from its biomes when all of them share it.
            Set<String> shared = biomes.stream()
                    .map(biome -> themes(biome, biome.getRegisteredName(), registryTags(biome)))
                    .<Set<String>>map(HashSet::new)
                    .reduce((left, right) -> {
                        left.retainAll(right);
                        return left;
                    })
                    .orElseThrow();
            Set<String> tags = registryTags(structure);
            tags.addAll(shared);
            tags.addAll(Icons.idThemes(id));
            return destination(Destination.Kind.STRUCTURE, id, tags);
        });
    }

    private static Destination destination(Destination.Kind kind, String id, Set<String> tags) {
        String icon = icons.resolve(kind, id, Icons.icon(kind, id, tags)).item();
        return new Destination(kind, id, tags, icon, tags.contains(Icons.OCEAN));
    }

    private static Set<String> themes(Holder<Biome> biome, String id, Set<String> tags) {
        Biome.ClimateSettings climate = biome.value().getModifiedClimateSettings();
        return Icons.biomeThemes(id, tags, climate.temperature(), climate.hasPrecipitation(), climate.downfall());
    }

    private static Set<String> registryTags(Holder<?> holder) {
        return holder.tags().map(tag -> tag.location().toString()).collect(Collectors.toCollection(HashSet::new));
    }
}
