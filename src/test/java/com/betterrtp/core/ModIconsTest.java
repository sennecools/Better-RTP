package com.betterrtp.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.betterrtp.core.Destination.Kind;
import com.betterrtp.core.ModIcons.Choice;
import com.betterrtp.core.ModIcons.Source;
import com.betterrtp.core.ModIcons.Tab;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ModIconsTest {
    private static final String VANILLA = "grass_block";

    private static ModIcons icons(List<String> items, Tab... tabs) {
        return new ModIcons(Map.of(), items, List.of(tabs));
    }

    private static Tab tab(String id, String icon) {
        return new Tab(id, () -> icon);
    }

    private static Choice biome(ModIcons icons, String id) {
        return icons.resolve(Kind.BIOME, id, VANILLA);
    }

    private static Choice structure(ModIcons icons, String id) {
        return icons.resolve(Kind.STRUCTURE, id, "filled_map");
    }

    private static Choice keyword(String item) {
        return new Choice(item, Source.KEYWORD);
    }

    @Test
    void overrideBeatsKeywordAndTab() {
        ModIcons icons = new ModIcons(
                Map.of("cataclysm:soul_black_smith", "cataclysm:monstrous_horn", "minecraft:plains", "minecraft:bell"),
                List.of("cataclysm:monstrous_horn", "cataclysm:black_steel_ingot", "minecraft:bell"),
                List.of(tab("cataclysm:main", "cataclysm:black_steel_ingot")));

        assertEquals(new Choice("cataclysm:monstrous_horn", Source.OVERRIDE),
                structure(icons, "cataclysm:soul_black_smith"));
        assertEquals(new Choice("minecraft:bell", Source.OVERRIDE), biome(icons, "minecraft:plains"));
    }

    @Test
    void overrideNamingAnUnknownItemIsSkipped() {
        ModIcons icons = new ModIcons(Map.of("mod:redwood", "mod:typo", "mod:maple", "minecraft:air"),
                List.of("mod:redwood_log", "mod:maple_log", "minecraft:air"), List.of());

        assertEquals(keyword("mod:redwood_log"), biome(icons, "mod:redwood"));
        assertEquals(keyword("mod:maple_log"), biome(icons, "mod:maple"));
    }

    @Test
    void biomesPreferNaturalItems() {
        ModIcons icons = icons(List.of("mod:redwood_boat", "mod:redwood_planks", "mod:redwood_log",
                "mod:redwood_sapling"));

        assertEquals(keyword("mod:redwood_sapling"), biome(icons, "mod:redwood_forest"));
    }

    @Test
    void structuresPreferIconicItems() {
        ModIcons icons = icons(List.of("mod:lich_spawn_egg", "mod:lich_wall", "mod:lich_trophy"));

        assertEquals(keyword("mod:lich_trophy"), structure(icons, "mod:lich_tower"));
        assertEquals(keyword("mod:naga_spawn_egg"),
                structure(icons(List.of("mod:naga_boat", "mod:naga_spawn_egg")), "mod:naga_courtyard"));
    }

    @Test
    void moreMatchedTokensBeatPreference() {
        ModIcons icons = icons(List.of("mod:maple_sapling", "mod:golden_maple_planks"));

        assertEquals(keyword("mod:golden_maple_planks"), biome(icons, "mod:golden_maple_woods"));
    }

    @Test
    void wholeWordsBeatFragments() {
        ModIcons icons = icons(List.of("mod:rosemary_sapling", "mod:rose_quartz"));

        assertEquals(keyword("mod:rose_quartz"), biome(icons, "mod:rose_fields"));
    }

    @Test
    void shortTokensNeedWholeWords() {
        ModIcons icons = icons(List.of("mod:smasher", "mod:washed_block", "mod:ash"));

        assertEquals(keyword("mod:ash"), biome(icons, "mod:ash_barrens"));
        assertEquals(Source.MOD_ITEM, biome(icons(List.of("mod:smasher")), "mod:ash_barrens").source());
    }

    @Test
    void pluralTokensMatchSingularItems() {
        assertEquals(keyword("mod:crystal_cluster"),
                biome(icons(List.of("mod:apple", "mod:crystal_cluster")), "mod:crystals"));
    }

    @Test
    void genericWordsOnlyCountWhenNothingElseDoes() {
        ModIcons icons = icons(List.of("mod:forest_moss", "mod:crimson_planks"));

        assertEquals(keyword("mod:crimson_planks"), biome(icons, "mod:crimson_forest"));
        assertEquals(keyword("mod:forest_moss"), biome(icons, "mod:forest"));
    }

    @Test
    void fillerWordsNeverMatch() {
        ModIcons icons = icons(List.of("mod:the_end_of_it"), tab("mod:main", "mod:the_end_of_it"));

        assertEquals(Source.CREATIVE_TAB, biome(icons, "mod:the_of_and_in").source());
    }

    @Test
    void keywordsNeverMatchAnotherNamespace() {
        ModIcons icons = icons(List.of("other:redwood_sapling", "mod:gear"));

        assertEquals(new Choice("mod:gear", Source.MOD_ITEM), biome(icons, "mod:redwood"));
    }

    @Test
    void debugItemsAreNeverPicked() {
        ModIcons icons = icons(List.of("mod:debug_redwood", "mod:redwood_placeholder", "mod:dummy", "mod:wrench"));

        assertEquals(new Choice("mod:wrench", Source.MOD_ITEM), biome(icons, "mod:redwood"));
        assertEquals(new Choice(VANILLA, Source.VANILLA),
                biome(icons(List.of("mod:debug_stick", "mod:dummy")), "mod:redwood"));
    }

    @Test
    void creativeTabIconFollowsKeywords() {
        ModIcons icons = icons(List.of("mod:wrench", "mod:main_gear"), tab("mod:main", "mod:main_gear"));

        assertEquals(new Choice("mod:main_gear", Source.CREATIVE_TAB), biome(icons, "mod:highlands"));
    }

    @Test
    void tabNamedAfterTheModBeatsOneWithOnlyItsIcon() {
        ModIcons icons = icons(List.of("mod:a", "mod:b"), tab("lib:shared", "mod:a"), tab("mod:main", "mod:b"));

        assertEquals("mod:b", biome(icons, "mod:highlands").item());
    }

    @Test
    void tabIsFoundByItsIconNamespace() {
        ModIcons icons = icons(List.of("mod:a", "mod:z"), tab("lib:shared", "mod:z"));

        assertEquals(new Choice("mod:z", Source.CREATIVE_TAB), biome(icons, "mod:highlands"));
    }

    @Test
    void emptyTabIconsAreSkipped() {
        ModIcons icons = icons(List.of("mod:a", "mod:b"),
                tab("mod:empty", "minecraft:air"), tab("mod:main", "mod:b"));

        assertEquals("mod:b", biome(icons, "mod:highlands").item());
    }

    @Test
    void tabSuppliersThatFailOnADedicatedServerAreSkipped() {
        AtomicInteger calls = new AtomicInteger();
        Tab clientOnly = new Tab("mod:client", () -> {
            calls.incrementAndGet();
            throw new RuntimeException("Attempted to load class for invalid dist DEDICATED_SERVER");
        });
        Tab missingClass = new Tab("mod:missing", () -> {
            throw new NoClassDefFoundError("net/minecraft/client/Minecraft");
        });

        ModIcons working = icons(List.of("mod:a", "mod:b"), clientOnly, missingClass, tab("mod:main", "mod:b"));
        assertEquals(new Choice("mod:b", Source.CREATIVE_TAB), biome(working, "mod:highlands"));
        assertEquals(new Choice("mod:b", Source.CREATIVE_TAB), biome(working, "mod:lowlands"));
        assertEquals(1, calls.get());

        assertEquals(new Choice("mod:a", Source.MOD_ITEM),
                biome(icons(List.of("mod:a"), clientOnly, missingClass), "mod:highlands"));
    }

    @Test
    void modItemFallbackIsIndependentOfRegistrationOrder() {
        List<String> items = List.of("mod:zinc", "mod:marble_block", "mod:anvil");

        assertEquals(new Choice("mod:marble_block", Source.MOD_ITEM), biome(icons(items), "mod:highlands"));
        assertEquals("mod:marble_block", biome(icons(items.reversed()), "mod:highlands").item());
        assertEquals("mod:opal", biome(icons(List.of("mod:zinc", "mod:opal")), "mod:highlands").item());
        assertEquals("mod:mod",
                biome(icons(List.of("mod:marble_block", "mod:mod")), "mod:highlands").item());
    }

    @Test
    void minecraftDestinationsKeepTheVanillaIcon() {
        ModIcons icons = icons(List.of("minecraft:cherry_log"), tab("minecraft:building", "minecraft:cherry_log"));

        assertEquals(new Choice("cherry_sapling", Source.VANILLA),
                icons.resolve(Kind.BIOME, "minecraft:cherry_grove", "cherry_sapling"));
    }

    @Test
    void datapackNamespacesWithoutItemsKeepTheVanillaIcon() {
        ModIcons icons = icons(List.of("other:thing"), tab("other:main", "other:thing"));

        assertEquals(new Choice(VANILLA, Source.VANILLA), biome(icons, "terralith:alpine_grove"));
        assertEquals(new Choice("filled_map", Source.VANILLA), structure(icons, "repurposed_structures:mineshaft"));
    }
}
