package com.betterrtp.core;

import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

public record Destination(Kind kind, String id, Set<String> tags, String icon, boolean ocean) {
    public enum Kind { RANDOM, BIOME, STRUCTURE }

    public Destination {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(icon, "icon");
        tags = Set.copyOf(tags);
    }

    public static Destination random() {
        String id = "betterrtp:random";
        return new Destination(Kind.RANDOM, id, Set.of(), Icons.icon(Kind.RANDOM, id, Set.of()), false);
    }

    public String name() {
        return Arrays.stream(id.substring(id.indexOf(':') + 1).split("[_/]+"))
                .filter(word -> !word.isEmpty())
                .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1))
                .collect(Collectors.joining(" "));
    }

    public boolean matches(String query) {
        String haystack = (name() + ' ' + id).toLowerCase(Locale.ROOT);
        return Arrays.stream(query.toLowerCase(Locale.ROOT).split("\\s+")).allMatch(haystack::contains);
    }
}
