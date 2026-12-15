package com.betterrtp.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Picks an item from a destination's own mod; one instance per server start or reload, so results never go stale. */
public final class ModIcons {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModIcons.class);
    private static final String AIR = "minecraft:air";
    private static final Set<String> FILLER_WORDS = Set.of("the", "of", "in", "and");
    private static final Set<String> GENERIC_WORDS = Set.of("biome", "structure", "village", "ruins", "forest");
    private static final Set<String> HIDDEN_WORDS = Set.of("debug", "dummy", "placeholder", "test", "internal");
    private static final List<String> BIOME_PREFERENCES = List.of("sapling", "leaves", "flower", "blossom", "log",
            "wood", "grass", "moss", "stone", "sand", "dirt", "crystal", "mushroom", "berry", "block");
    private static final List<String> STRUCTURE_PREFERENCES = List.of("trophy", "key", "eye", "totem", "crown",
            "heart", "banner", "brick", "stone", "ingot", "sword", "spawn_egg");
    // Shorter words occur inside too many unrelated ones ("ash" in "smasher") to match as fragments.
    private static final int FRAGMENT_LENGTH = 4;

    public enum Source { OVERRIDE, KEYWORD, CREATIVE_TAB, MOD_ITEM, VANILLA }

    public record Choice(String item, Source source) {}

    public record Tab(String id, Supplier<String> icon) {}

    private record LoadedTab(String namespace, String icon) {}

    private record Destined(Destination.Kind kind, String id) {}

    private record Candidate(String item, int score, int preference) {}

    private final Map<String, String> overrides;
    private final Set<String> items;
    private final Map<String, List<String>> itemsByNamespace;
    private final List<Tab> tabs;
    private final Map<Destined, Choice> choices = new HashMap<>();
    private List<LoadedTab> loadedTabs;

    public ModIcons(Map<String, String> overrides, Collection<String> items, List<Tab> tabs) {
        this.overrides = Map.copyOf(overrides);
        this.items = items.stream().filter(item -> !item.equals(AIR)).collect(Collectors.toUnmodifiableSet());
        this.itemsByNamespace = this.items.stream()
                .filter(item -> words(path(item)).stream().noneMatch(HIDDEN_WORDS::contains))
                .sorted(Comparator.comparingInt(String::length).thenComparing(Comparator.naturalOrder()))
                .collect(Collectors.groupingBy(ModIcons::namespace));
        this.tabs = List.copyOf(tabs);
    }

    public Choice resolve(Destination.Kind kind, String id, String vanilla) {
        return choices.computeIfAbsent(new Destined(kind, id), key -> {
            Choice choice = choose(kind, id, vanilla);
            LOGGER.debug("Icon for {} {}: {} ({})", kind, id, choice.item(), choice.source());
            return choice;
        });
    }

    /** How many resolved destinations each step of the chain decided. */
    public Map<Source, Long> summary() {
        return choices.values().stream()
                .collect(Collectors.groupingBy(Choice::source, () -> new EnumMap<>(Source.class), Collectors.counting()));
    }

    private Choice choose(Destination.Kind kind, String id, String vanilla) {
        String override = overrides.get(id);
        if (override != null) {
            if (items.contains(override)) return new Choice(override, Source.OVERRIDE);
            LOGGER.warn("iconOverrides for {} names {}, which is not a registered item", id, override);
        }
        String namespace = namespace(id);
        if (namespace.equals("minecraft")) return new Choice(vanilla, Source.VANILLA);
        List<String> own = itemsByNamespace.getOrDefault(namespace, List.of());
        List<String> preferences = kind == Destination.Kind.STRUCTURE ? STRUCTURE_PREFERENCES : BIOME_PREFERENCES;
        return keyword(own, path(id), preferences).map(item -> new Choice(item, Source.KEYWORD))
                .or(() -> tabIcon(namespace).map(item -> new Choice(item, Source.CREATIVE_TAB)))
                .or(() -> signature(own, namespace, preferences).map(item -> new Choice(item, Source.MOD_ITEM)))
                .orElseGet(() -> new Choice(vanilla, Source.VANILLA));
    }

    private static Optional<String> keyword(List<String> own, String path, List<String> preferences) {
        List<String> tokens = tokens(path);
        return own.stream()
                .map(item -> new Candidate(item, score(path(item), tokens), preference(path(item), preferences)))
                .filter(candidate -> candidate.score() > 0)
                .min(Comparator.comparingInt((Candidate candidate) -> -candidate.score())
                        .thenComparingInt(Candidate::preference))
                .map(Candidate::item);
    }

    private static List<String> tokens(String path) {
        List<String> tokens = words(path).stream()
                .filter(word -> !FILLER_WORDS.contains(word) && !word.chars().allMatch(Character::isDigit))
                .distinct()
                .toList();
        List<String> specific = tokens.stream().filter(word -> !GENERIC_WORDS.contains(word)).toList();
        return specific.isEmpty() ? tokens : specific;
    }

    // A whole word counts double a fragment, so more matched tokens or cleaner matches rank first.
    private static int score(String itemPath, List<String> tokens) {
        Set<String> words = new HashSet<>(words(itemPath));
        int score = 0;
        for (String token : tokens) {
            String singular = token.length() > FRAGMENT_LENGTH && token.endsWith("s")
                    ? token.substring(0, token.length() - 1) : token;
            if (words.contains(token) || words.contains(singular) || words.contains(token + 's')) {
                score += 2;
            } else if (singular.length() >= FRAGMENT_LENGTH && itemPath.contains(singular)) {
                score += 1;
            }
        }
        return score;
    }

    private static int preference(String itemPath, List<String> preferences) {
        String padded = '_' + String.join("_", words(itemPath)) + '_';
        for (int rank = 0; rank < preferences.size(); rank++) {
            String word = preferences.get(rank);
            if (padded.contains('_' + word + '_') || padded.contains('_' + word + "s_")) return rank;
        }
        return preferences.size();
    }

    private static Optional<String> signature(List<String> own, String namespace, List<String> preferences) {
        return own.stream().min(Comparator
                .comparing((String item) -> !path(item).equals(namespace))
                .thenComparingInt(item -> preference(path(item), preferences)));
    }

    private Optional<String> tabIcon(String namespace) {
        return loadedTabs().stream()
                .filter(tab -> tab.namespace().equals(namespace))
                .findFirst()
                .or(() -> loadedTabs().stream().filter(tab -> namespace(tab.icon()).equals(namespace)).findFirst())
                .map(LoadedTab::icon);
    }

    private List<LoadedTab> loadedTabs() {
        if (loadedTabs == null) {
            loadedTabs = new ArrayList<>();
            for (Tab tab : tabs) {
                // Icon suppliers are mod code and may reach for client-only classes on a dedicated server.
                try {
                    String icon = tab.icon().get();
                    if (!icon.equals(AIR)) loadedTabs.add(new LoadedTab(namespace(tab.id()), icon));
                } catch (RuntimeException | LinkageError e) {
                    LOGGER.warn("Skipping the icon of creative tab {}: {}", tab.id(), e.toString());
                }
            }
        }
        return loadedTabs;
    }

    private static List<String> words(String path) {
        return Arrays.stream(path.split("[_/.-]+")).filter(word -> !word.isEmpty()).toList();
    }

    private static String namespace(String id) {
        return id.substring(0, id.indexOf(':'));
    }

    private static String path(String id) {
        return id.substring(id.indexOf(':') + 1);
    }
}
