package com.betterrtp.ui;

import java.util.List;

/** One page of a list: entries {@code from} (inclusive) to {@code to} (exclusive). */
record Pages(int page, int count, int from, int to) {
    static Pages of(int size, int perPage, int requested) {
        int count = Math.max(1, Math.ceilDiv(size, perPage));
        int page = Math.clamp(requested, 0, count - 1);
        int from = page * perPage;
        return new Pages(page, count, from, Math.min(size, from + perPage));
    }

    /** Steps through "no filter" (null) followed by every option, wrapping at both ends. */
    static String cycle(List<String> options, String current, int step) {
        int position = current == null ? 0 : options.indexOf(current) + 1;
        int next = Math.floorMod(position + step, options.size() + 1);
        return next == 0 ? null : options.get(next - 1);
    }
}
