package com.betterrtp.core;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Icons {
    public static final String OCEAN = "betterrtp:theme/ocean";
    public static final String RIVER = "betterrtp:theme/river";
    public static final String BEACH = "betterrtp:theme/beach";
    public static final String FOREST = "betterrtp:theme/forest";
    public static final String JUNGLE = "betterrtp:theme/jungle";
    public static final String TAIGA = "betterrtp:theme/taiga";
    public static final String PLAINS = "betterrtp:theme/plains";
    public static final String SAVANNA = "betterrtp:theme/savanna";
    public static final String DESERT = "betterrtp:theme/desert";
    public static final String BADLANDS = "betterrtp:theme/badlands";
    public static final String SWAMP = "betterrtp:theme/swamp";
    public static final String MOUNTAIN = "betterrtp:theme/mountain";
    public static final String CAVE = "betterrtp:theme/cave";
    public static final String MUSHROOM = "betterrtp:theme/mushroom";
    public static final String NETHER = "betterrtp:theme/nether";
    public static final String END = "betterrtp:theme/end";
    public static final String SNOWY = "betterrtp:theme/snowy";
    public static final String COLD = "betterrtp:theme/cold";
    public static final String HOT = "betterrtp:theme/hot";
    public static final String DRY = "betterrtp:theme/dry";
    public static final String WET = "betterrtp:theme/wet";

    private static final Map<String, String> TAG_THEMES = Map.ofEntries(
            Map.entry("is_ocean", OCEAN), Map.entry("is_deep_ocean", OCEAN), Map.entry("is_shallow_ocean", OCEAN),
            Map.entry("is_river", RIVER), Map.entry("is_beach", BEACH), Map.entry("is_forest", FOREST),
            Map.entry("is_birch_forest", FOREST), Map.entry("is_flower_forest", FOREST),
            Map.entry("is_jungle", JUNGLE), Map.entry("is_taiga", TAIGA), Map.entry("is_plains", PLAINS),
            Map.entry("is_snowy_plains", PLAINS), Map.entry("is_savanna", SAVANNA), Map.entry("is_desert", DESERT),
            Map.entry("is_badlands", BADLANDS), Map.entry("is_swamp", SWAMP), Map.entry("is_mountain", MOUNTAIN),
            Map.entry("is_cave", CAVE), Map.entry("is_underground", CAVE), Map.entry("is_mushroom", MUSHROOM),
            Map.entry("is_nether", NETHER), Map.entry("is_end", END), Map.entry("is_snowy", SNOWY),
            Map.entry("is_icy", SNOWY), Map.entry("is_aquatic_icy", SNOWY), Map.entry("is_cold", COLD),
            Map.entry("is_hot", HOT), Map.entry("is_dry", DRY), Map.entry("is_wet", WET));

    private static final Map<String, String> WORD_THEMES = Map.ofEntries(
            Map.entry("ocean", OCEAN), Map.entry("river", RIVER), Map.entry("beach", BEACH),
            Map.entry("shore", BEACH), Map.entry("forest", FOREST), Map.entry("woods", FOREST),
            Map.entry("grove", FOREST), Map.entry("jungle", JUNGLE), Map.entry("taiga", TAIGA),
            Map.entry("plains", PLAINS), Map.entry("meadow", PLAINS), Map.entry("savanna", SAVANNA),
            Map.entry("desert", DESERT), Map.entry("badlands", BADLANDS), Map.entry("mesa", BADLANDS),
            Map.entry("swamp", SWAMP), Map.entry("marsh", SWAMP), Map.entry("bog", SWAMP),
            Map.entry("mountain", MOUNTAIN), Map.entry("mountains", MOUNTAIN), Map.entry("peaks", MOUNTAIN),
            Map.entry("slopes", MOUNTAIN), Map.entry("cave", CAVE), Map.entry("caves", CAVE),
            Map.entry("mushroom", MUSHROOM), Map.entry("nether", NETHER), Map.entry("end", END),
            Map.entry("snowy", SNOWY), Map.entry("snow", SNOWY), Map.entry("frozen", SNOWY),
            Map.entry("ice", SNOWY));

    // First match wins, so longer phrases precede the words they contain.
    private static final List<Rule> STRUCTURE_ICONS = List.of(
            new Rule("end_city", "purpur_block"), new Rule("ancient_city", "sculk_catalyst"),
            new Rule("trial_chambers", "trial_spawner"), new Rule("trail_ruins", "brush"),
            new Rule("ruined_portal", "crying_obsidian"), new Rule("buried_treasure", "chest"),
            new Rule("ocean_ruin", "mossy_cobblestone"), new Rule("shipwreck", "oak_boat"),
            new Rule("monument", "prismarine"), new Rule("mansion", "dark_oak_log"),
            new Rule("village", "bell"), new Rule("outpost", "crossbow"),
            new Rule("fortress", "nether_bricks"), new Rule("bastion", "gilded_blackstone"),
            new Rule("stronghold", "ender_eye"), new Rule("mineshaft", "rail"), new Rule("mine", "rail"),
            new Rule("igloo", "snow_block"), new Rule("hut", "cauldron"),
            new Rule("jungle_pyramid", "mossy_cobblestone"), new Rule("jungle_temple", "mossy_cobblestone"),
            new Rule("pyramid", "sandstone"), new Rule("fossil", "bone"), new Rule("dungeon", "spawner"),
            new Rule("temple", "chiseled_stone_bricks"), new Rule("ruin", "cracked_stone_bricks"),
            new Rule("ruins", "cracked_stone_bricks"), new Rule("ship", "oak_boat"),
            new Rule("tower", "stone_bricks"), new Rule("camp", "campfire"));

    private static final List<Rule> BIOME_ID_ICONS = List.of(
            new Rule("cherry", "cherry_sapling"), new Rule("birch", "birch_sapling"),
            new Rule("dark_forest", "dark_oak_sapling"), new Rule("sunflower", "sunflower"),
            new Rule("flower", "poppy"), new Rule("bamboo", "bamboo"),
            new Rule("mangrove", "mangrove_propagule"), new Rule("lush", "moss_block"),
            new Rule("dripstone", "pointed_dripstone"), new Rule("deep_dark", "sculk"),
            new Rule("crimson", "crimson_fungus"), new Rule("warped", "warped_fungus"),
            new Rule("soul", "soul_sand"), new Rule("basalt", "basalt"), new Rule("ice_spikes", "packed_ice"));

    private static final List<Rule> BIOME_THEME_ICONS = List.of(
            new Rule(MUSHROOM, "red_mushroom_block"), new Rule(CAVE, "deepslate"),
            new Rule(NETHER, "netherrack"), new Rule(END, "end_stone"), new Rule(RIVER, "water_bucket"),
            new Rule(BEACH, "turtle_egg"), new Rule(BADLANDS, "red_sand"), new Rule(DESERT, "cactus"),
            new Rule(SWAMP, "lily_pad"), new Rule(JUNGLE, "jungle_sapling"), new Rule(TAIGA, "spruce_sapling"),
            new Rule(SAVANNA, "acacia_sapling"), new Rule(MOUNTAIN, "stone"), new Rule(SNOWY, "snow_block"),
            new Rule(FOREST, "oak_sapling"), new Rule(PLAINS, "short_grass"));

    private record Rule(String key, String icon) {}

    private Icons() {}

    public static Set<String> idThemes(String id) {
        Set<String> themes = new HashSet<>();
        for (String word : path(id).split("[_/]+")) {
            String theme = WORD_THEMES.get(word);
            if (theme != null) themes.add(theme);
        }
        if (themes.contains(SNOWY)) themes.add(COLD);
        return Set.copyOf(themes);
    }

    public static Set<String> biomeThemes(
            String id, Set<String> tags, float temperature, boolean precipitation, float downfall) {
        Set<String> themes = new HashSet<>(idThemes(id));
        for (String tag : tags) {
            if (!tag.startsWith("c:") && !tag.startsWith("minecraft:")) continue;
            String path = path(tag);
            int slash = path.indexOf('/');
            String theme = TAG_THEMES.get(slash < 0 ? path : path.substring(0, slash));
            if (theme != null) themes.add(theme);
        }
        if (temperature < 0.15F) {
            themes.add(COLD);
            if (precipitation) themes.add(SNOWY);
        }
        if (temperature >= 1.0F) {
            themes.add(HOT);
            if (!precipitation) themes.add(DRY);
        }
        if (precipitation && downfall >= 0.85F) themes.add(WET);
        if (themes.contains(SNOWY)) themes.add(COLD);
        return Set.copyOf(themes);
    }

    public static String icon(Destination.Kind kind, String id, Set<String> tags) {
        return switch (kind) {
            case RANDOM -> "ender_pearl";
            case STRUCTURE -> byId(STRUCTURE_ICONS, id, "filled_map");
            case BIOME -> byId(BIOME_ID_ICONS, id, byTheme(tags));
        };
    }

    private static String byTheme(Set<String> tags) {
        if (tags.contains(OCEAN)) return tags.contains(SNOWY) ? "ice" : "kelp";
        return BIOME_THEME_ICONS.stream()
                .filter(rule -> tags.contains(rule.key()))
                .map(Rule::icon)
                .findFirst()
                .orElse("grass_block");
    }

    private static String byId(List<Rule> rules, String id, String fallback) {
        String words = '_' + path(id).replace('/', '_') + '_';
        return rules.stream()
                .filter(rule -> words.contains('_' + rule.key() + '_'))
                .map(Rule::icon)
                .findFirst()
                .orElse(fallback);
    }

    private static String path(String id) {
        return id.substring(id.indexOf(':') + 1);
    }
}
