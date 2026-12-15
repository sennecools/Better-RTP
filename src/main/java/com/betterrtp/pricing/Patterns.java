package com.betterrtp.pricing;

import com.betterrtp.core.Destination;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class Patterns {
    private static final Pattern VALID = Pattern.compile("#?[a-z0-9_.:/*-]+");

    private final Set<String> values;
    private final List<Pattern> ids = new ArrayList<>();
    private final List<Pattern> tags = new ArrayList<>();

    public Patterns(Set<String> values) {
        this.values = Set.copyOf(values);
        for (String value : this.values) {
            // A literal without a namespace can never equal an id or tag.
            if (!VALID.matcher(value).matches() || !(value.contains(":") || value.contains("*"))) {
                throw new IllegalArgumentException("invalid pattern \"" + value
                        + "\": expected namespace:path or #namespace:path, * allowed");
            }
            if (value.startsWith("#")) {
                tags.add(glob(value.substring(1)));
            } else {
                ids.add(glob(value));
            }
        }
    }

    public Set<String> values() {
        return values;
    }

    public boolean matches(Destination destination) {
        if (matchesAny(ids, destination.id())) {
            return true;
        }
        for (String tag : destination.tags()) {
            if (matchesAny(tags, tag)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Patterns patterns && values.equals(patterns.values);
    }

    @Override
    public int hashCode() {
        return values.hashCode();
    }

    @Override
    public String toString() {
        return values.toString();
    }

    private static boolean matchesAny(List<Pattern> patterns, String value) {
        for (Pattern pattern : patterns) {
            if (pattern.matcher(value).matches()) {
                return true;
            }
        }
        return false;
    }

    private static Pattern glob(String glob) {
        return Pattern.compile(Arrays.stream(glob.split("\\*", -1))
                .map(Pattern::quote)
                .collect(Collectors.joining(".*")));
    }
}
