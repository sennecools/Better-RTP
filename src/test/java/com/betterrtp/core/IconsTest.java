package com.betterrtp.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.betterrtp.core.Destination.Kind;
import java.util.Set;
import org.junit.jupiter.api.Test;

class IconsTest {
    @Test
    void themesComeFromConventionTags() {
        assertEquals(Set.of(Icons.MOUNTAIN, Icons.HOT),
                Icons.biomeThemes("mod:a", Set.of("c:is_mountain/peak", "c:is_hot/overworld"), 0.5F, true, 0.5F));
        assertEquals(Set.of(Icons.OCEAN),
                Icons.biomeThemes("mod:b", Set.of("minecraft:is_deep_ocean"), 0.5F, true, 0.5F));
    }

    @Test
    void foreignTagNamespacesAreIgnored() {
        assertEquals(Set.of(), Icons.biomeThemes("mod:a", Set.of("mod:is_ocean"), 0.5F, true, 0.5F));
    }

    @Test
    void themesComeFromClimate() {
        assertEquals(Set.of(Icons.COLD, Icons.SNOWY), Icons.biomeThemes("mod:a", Set.of(), 0.0F, true, 0.5F));
        assertEquals(Set.of(Icons.HOT, Icons.DRY), Icons.biomeThemes("mod:a", Set.of(), 2.0F, false, 0.0F));
        assertEquals(Set.of(Icons.WET), Icons.biomeThemes("mod:a", Set.of(), 0.8F, true, 0.9F));
    }

    @Test
    void themesComeFromWholeIdWords() {
        assertEquals(Set.of(Icons.SNOWY, Icons.COLD, Icons.TAIGA), Icons.idThemes("minecraft:snowy_taiga"));
        assertEquals(Set.of(Icons.CAVE), Icons.idThemes("mod:cave/granite_caves"));
        assertEquals(Set.of(), Icons.idThemes("mod:riverside_spice"));
    }

    @Test
    void biomeIconsPreferTheIdThenThemes() {
        assertEquals("cherry_sapling", Icons.icon(Kind.BIOME, "minecraft:cherry_grove", Set.of(Icons.FOREST)));
        assertEquals("kelp", Icons.icon(Kind.BIOME, "mod:abyss", Set.of(Icons.OCEAN)));
        assertEquals("ice", Icons.icon(Kind.BIOME, "mod:abyss", Set.of(Icons.OCEAN, Icons.SNOWY)));
        assertEquals("grass_block", Icons.icon(Kind.BIOME, "mod:abyss", Set.of()));
    }

    @Test
    void structureIconsMatchWholeWords() {
        assertEquals("bell", Icons.icon(Kind.STRUCTURE, "minecraft:village_plains", Set.of()));
        assertEquals("mossy_cobblestone", Icons.icon(Kind.STRUCTURE, "minecraft:jungle_pyramid", Set.of()));
        assertEquals("sandstone", Icons.icon(Kind.STRUCTURE, "minecraft:desert_pyramid", Set.of()));
        assertEquals("crying_obsidian", Icons.icon(Kind.STRUCTURE, "minecraft:ruined_portal_nether", Set.of()));
        assertEquals("filled_map", Icons.icon(Kind.STRUCTURE, "mod:worship_site", Set.of()));
    }

    @Test
    void randomHasItsOwnIcon() {
        assertEquals(Destination.random().icon(), Icons.icon(Kind.RANDOM, "betterrtp:random", Set.of()));
        assertTrue(!Destination.random().icon().isEmpty());
    }
}
