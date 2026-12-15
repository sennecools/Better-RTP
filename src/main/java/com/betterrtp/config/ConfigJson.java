package com.betterrtp.config;

import com.betterrtp.pricing.Patterns;
import com.betterrtp.pricing.Rate;
import com.betterrtp.pricing.Tier;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

final class ConfigJson {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String HELP = "_help";

    private ConfigJson() {
    }

    static String write(Settings s) {
        JsonObject root = new JsonObject();
        root.add(HELP, help());
        root.addProperty("minRadius", s.minRadius());
        root.addProperty("maxRadius", s.maxRadius());
        root.addProperty("samples", s.samples());
        root.addProperty("warmupSeconds", s.warmupSeconds());
        root.addProperty("overrideRtp", s.overrideRtp());
        root.addProperty("reductionPerLevel", s.reductionPerLevel());
        root.addProperty("maxReduction", s.maxReduction());
        root.add("random", GSON.toJsonTree(s.random()));
        root.add("biome", GSON.toJsonTree(s.biome()));
        root.add("structure", GSON.toJsonTree(s.structure()));
        root.add("blacklist", GSON.toJsonTree(s.blacklist().values().stream().sorted().toList()));
        root.add("tiers", GSON.toJsonTree(s.tiers().stream().map(ConfigJson::tier).toList()));
        root.add("iconOverrides", GSON.toJsonTree(new TreeMap<>(s.iconOverrides())));
        return GSON.toJson(root) + "\n";
    }

    // JSON has no comments, so the documentation travels as data that read() ignores.
    private static JsonObject help() {
        JsonObject help = new JsonObject();
        help.addProperty("minRadius", "Closest distance in blocks from where the player stands.");
        help.addProperty("maxRadius", "Farthest distance in blocks from where the player stands.");
        help.addProperty("samples", "Candidate positions tried per search (1-1024).");
        help.addProperty("warmupSeconds", "Seconds a player waits before the teleport happens (0-3600).");
        help.addProperty("overrideRtp", "Replace an /rtp command that another mod already registered.");
        help.addProperty("reductionPerLevel", "Fraction of the cooldown removed per player level (0-1).");
        help.addProperty("maxReduction", "Largest fraction of the cooldown that levels can remove (0-1).");
        help.addProperty("random", "price in whole coins and cooldownSeconds before level reduction.");
        help.addProperty("biome", "Same fields as random.");
        help.addProperty("structure", "Same fields as random, for every structure that no tier matches.");
        help.addProperty("blacklist", "Never offered: \"namespace:id\" or \"#namespace:tag\", * is a wildcard.");
        help.addProperty("tiers", "Structure tiers, first match wins; match uses blacklist patterns. "
                + "Tiers and blacklist are exactly what is listed; other omitted settings use built-in defaults.");
        help.addProperty("iconOverrides", "Menu icon per biome or structure ID, such as "
                + "{\"cataclysm:soul_black_smith\": \"cataclysm:monstrous_horn\"}. "
                + "Others are picked from the destination's mod.");
        return help;
    }

    private static JsonObject tier(Tier tier) {
        JsonObject json = new JsonObject();
        json.addProperty("name", tier.name());
        json.addProperty("price", tier.rate().price());
        json.addProperty("cooldownSeconds", tier.rate().cooldownSeconds());
        json.add("match", GSON.toJsonTree(tier.match().values().stream().sorted().toList()));
        return json;
    }

    static Settings read(String text) {
        Table root = new Table("", parse(text));
        root.discard(HELP);
        Settings defaults = Settings.defaults();
        Settings settings = new Settings(
                root.integer("minRadius", defaults.minRadius()),
                root.integer("maxRadius", defaults.maxRadius()),
                root.integer("samples", defaults.samples()),
                root.integer("warmupSeconds", defaults.warmupSeconds()),
                root.bool("overrideRtp", defaults.overrideRtp()),
                root.decimal("reductionPerLevel", defaults.reductionPerLevel()),
                root.decimal("maxReduction", defaults.maxReduction()),
                rate(root.table("random"), defaults.random()),
                rate(root.table("biome"), defaults.biome()),
                rate(root.table("structure"), defaults.structure()),
                root.tables("tiers").stream().map(ConfigJson::tier).toList(),
                new Patterns(root.strings("blacklist")),
                root.stringMap("iconOverrides"));
        root.done();
        return settings;
    }

    // Read token by token: Gson's tree parser is lenient and silently keeps the last duplicate key.
    private static Map<?, ?> parse(String text) {
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            if (value(reader) instanceof Map<?, ?> root && reader.peek() == JsonToken.END_DOCUMENT) {
                return root;
            }
            throw new IllegalArgumentException("invalid JSON: expected a single object");
        } catch (IOException e) {
            throw new IllegalArgumentException("invalid JSON: " + e.getMessage(), e);
        }
    }

    private static Object value(JsonReader reader) throws IOException {
        return switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                Map<String, Object> object = new LinkedHashMap<>();
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    if (object.put(key, value(reader)) != null) {
                        throw new IllegalArgumentException("duplicate key at " + reader.getPath());
                    }
                }
                reader.endObject();
                yield object;
            }
            case BEGIN_ARRAY -> {
                List<Object> array = new ArrayList<>();
                reader.beginArray();
                while (reader.hasNext()) {
                    array.add(value(reader));
                }
                reader.endArray();
                yield array;
            }
            case STRING -> reader.nextString();
            case NUMBER -> new BigDecimal(reader.nextString());
            case BOOLEAN -> reader.nextBoolean();
            default -> throw new IllegalArgumentException("unexpected " + reader.peek() + " at " + reader.getPath());
        };
    }

    private static Rate rate(Table table, Rate fallback) {
        Rate rate = new Rate(table.number("price", fallback.price()),
                table.integer("cooldownSeconds", fallback.cooldownSeconds()));
        table.done();
        return rate;
    }

    private static Tier tier(Table table) {
        table.require("name", "price", "cooldownSeconds", "match");
        Tier tier = new Tier(table.string("name"), new Rate(table.number("price", 0),
                table.integer("cooldownSeconds", 0)), new Patterns(table.strings("match")));
        table.done();
        return tier;
    }

    // Keys are removed as they are read, so whatever is left is a typo.
    private static final class Table {
        private final String path;
        private final Map<String, Object> values;

        Table(String path, Map<?, ?> object) {
            this.path = path;
            this.values = new LinkedHashMap<>();
            object.forEach((key, value) -> values.put((String) key, value));
        }

        void discard(String key) {
            values.remove(key);
        }

        void require(String... keys) {
            for (String key : keys) {
                if (!values.containsKey(key)) {
                    throw invalid(key, "is required");
                }
            }
        }

        long number(String key, long fallback) {
            Object value = values.remove(key);
            if (value == null) {
                return fallback;
            }
            if (value instanceof BigDecimal number) {
                try {
                    return number.longValueExact();
                } catch (ArithmeticException e) {
                    throw invalid(key, "must be a whole number in range");
                }
            }
            throw invalid(key, "must be a whole number");
        }

        int integer(String key, int fallback) {
            long value = number(key, fallback);
            if (value != (int) value) {
                throw invalid(key, "is out of range");
            }
            return (int) value;
        }

        double decimal(String key, double fallback) {
            Object value = values.remove(key);
            if (value == null) {
                return fallback;
            }
            if (value instanceof Number number) {
                return number.doubleValue();
            }
            throw invalid(key, "must be a number");
        }

        boolean bool(String key, boolean fallback) {
            Object value = values.remove(key);
            if (value == null) {
                return fallback;
            }
            if (value instanceof Boolean bool) {
                return bool;
            }
            throw invalid(key, "must be true or false");
        }

        String string(String key) {
            if (values.remove(key) instanceof String string) {
                return string;
            }
            throw invalid(key, "must be a string");
        }

        Set<String> strings(String key) {
            Set<String> strings = new LinkedHashSet<>();
            for (Object element : list(key)) {
                if (!(element instanceof String string)) {
                    throw invalid(key, "must contain only strings");
                }
                strings.add(string);
            }
            return strings;
        }

        Map<String, String> stringMap(String key) {
            Map<String, String> strings = new LinkedHashMap<>();
            Table table = table(key);
            for (String name : List.copyOf(table.values.keySet())) {
                strings.put(name, table.string(name));
            }
            return strings;
        }

        Table table(String key) {
            Object value = values.remove(key);
            if (value == null) {
                return new Table(path + key + ".", Map.of());
            }
            if (value instanceof Map<?, ?> object) {
                return new Table(path + key + ".", object);
            }
            throw invalid(key, "must be an object");
        }

        List<Table> tables(String key) {
            List<Table> tables = new ArrayList<>();
            for (Object element : list(key)) {
                if (!(element instanceof Map<?, ?> object)) {
                    throw invalid(key, "must be an array of objects");
                }
                tables.add(new Table(path + key + "[" + tables.size() + "].", object));
            }
            return tables;
        }

        void done() {
            if (!values.isEmpty()) {
                throw invalid(values.keySet().iterator().next(), "is not a known setting");
            }
        }

        private List<?> list(String key) {
            Object value = values.remove(key);
            if (value == null) {
                return List.of();
            }
            if (value instanceof List<?> list) {
                return list;
            }
            throw invalid(key, "must be an array");
        }

        private IllegalArgumentException invalid(String key, String problem) {
            return new IllegalArgumentException(path + key + " " + problem);
        }
    }
}
