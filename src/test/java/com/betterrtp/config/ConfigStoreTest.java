package com.betterrtp.config;

import com.betterrtp.core.Destination;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigStoreTest {
    @TempDir
    Path dir;

    private Path file() {
        return dir.resolve("config/betterrtp.json");
    }

    private ConfigStore storeWith(String json) throws IOException {
        Files.createDirectories(file().getParent());
        Files.writeString(file(), json);
        return new ConfigStore(file());
    }

    @Test
    void servesDefaultsBeforeFirstReload() {
        assertEquals(Settings.defaults(), new ConfigStore(file()).get());
    }

    @Test
    void reloadWritesADocumentedDefaultFileThatReadsBackAsDefaults() throws IOException {
        ConfigStore store = new ConfigStore(file());
        store.reload();

        JsonObject written = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
        Set<String> documented = written.getAsJsonObject("_help").keySet();
        Set<String> settings = new HashSet<>(written.keySet());
        settings.remove("_help");
        assertEquals(settings, documented);
        assertEquals(Settings.defaults(), store.get());

        ConfigStore second = new ConfigStore(file());
        second.reload();
        assertEquals(Settings.defaults(), second.get());
    }

    @Test
    void reloadPicksUpEditsWithoutRewritingTheFile() throws IOException {
        String json = """
                {
                  "minRadius": 10,
                  "maxRadius": 20,
                  "samples": 4,
                  "warmupSeconds": 0,
                  "overrideRtp": true,
                  "reductionPerLevel": 0,
                  "maxReduction": 1,
                  "blacklist": ["minecraft:swamp"],
                  "biome": {"price": 7},
                  "tiers": [{"name": "vault", "price": 9000, "cooldownSeconds": 5, "match": ["#mod:vaults"]}]
                }
                """;
        ConfigStore store = storeWith(json);
        store.reload();
        Settings s = store.get();

        assertEquals(10, s.minRadius());
        assertEquals(20, s.maxRadius());
        assertEquals(4, s.samples());
        assertEquals(0, s.warmupSeconds());
        assertTrue(s.overrideRtp());
        assertEquals(0.0, s.reductionPerLevel());
        assertEquals(1.0, s.maxReduction());
        assertEquals(Set.of("minecraft:swamp"), s.blacklist().values());
        assertEquals(7, s.biome().price());
        assertEquals(Settings.defaults().biome().cooldownSeconds(), s.biome().cooldownSeconds());
        assertEquals(Settings.defaults().structure(), s.structure());
        assertEquals(9000, s.price(new Destination(Destination.Kind.STRUCTURE, "mod:v", Set.of("mod:vaults"),
                "map", false)));
        assertEquals(json, Files.readString(file()));
    }

    @Test
    void iconOverridesAreReadAndDefaultToNone() throws IOException {
        ConfigStore store = storeWith("{\"iconOverrides\": {\"cataclysm:soul_black_smith\": \"cataclysm:monstrous_horn\"}}");
        store.reload();

        assertEquals(Map.of("cataclysm:soul_black_smith", "cataclysm:monstrous_horn"), store.get().iconOverrides());
        assertEquals(Map.of(), Settings.defaults().iconOverrides());
    }

    @Test
    void tiersAndBlacklistAreExactlyWhatTheFileSays() throws IOException {
        ConfigStore store = storeWith("{\"samples\": 8}");
        store.reload();

        assertEquals(List.of(), store.get().tiers());
        assertEquals(Set.of(), store.get().blacklist().values());
    }

    @Test
    void invalidFilesThrowAndKeepThePreviousSettings() throws IOException {
        ConfigStore store = storeWith("{\"samples\": 8}");
        store.reload();
        Settings previous = store.get();

        String tier = "{\"name\": \"a\", \"price\": 1, \"cooldownSeconds\": 1, \"match\": [\"*\"]}";
        for (String bad : List.of(
                "",
                "[]",
                "{\"samples\": }",
                "{\"samples\": 3} {}",
                "{samples: 3}",
                "// comment\n{}",
                "{\"samples\": 1, \"samples\": 2}",
                "{\"random\": {\"price\": 1, \"price\": 2}}",
                "{\"samples\": null}",
                "{\"samples\": 0}",
                "{\"samples\": \"8\"}",
                "{\"samples\": 1.5}",
                "{\"samples\": 4294967297}",
                "{\"overrideRtp\": 1}",
                "{\"sampels\": 8}",
                "{\"random\": {\"cost\": 1}}",
                "{\"random\": 1}",
                "{\"blacklist\": \"minecraft:swamp\"}",
                "{\"blacklist\": [1]}",
                "{\"tiers\": [{\"name\": \"a\", \"price\": 1, \"cooldownSeconds\": 1}]}",
                "{\"tiers\": [{\"name\": \"a\", \"price\": 1, \"cooldownSeconds\": 1, \"match\": []}]}",
                "{\"tiers\": [" + tier + ", " + tier + "]}",
                "{\"iconOverrides\": []}",
                "{\"iconOverrides\": {\"mod:a\": 1}}",
                "{\"iconOverrides\": {\"mod:a\": \"bell\"}}",
                "{\"iconOverrides\": {\"village\": \"minecraft:bell\"}}",
                "{\"iconOverrides\": {\"mod:a\": \"mod:Not Valid\"}}")) {
            Files.writeString(file(), bad);
            assertThrows(IllegalArgumentException.class, store::reload, bad);
            assertEquals(previous, store.get(), bad);
        }
    }

    @Test
    void unreadableFileThrowsIOException() throws IOException {
        Files.createDirectories(file());

        assertThrows(IOException.class, () -> new ConfigStore(file()).reload());
    }
}
