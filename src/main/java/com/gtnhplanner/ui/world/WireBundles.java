package com.gtnhplanner.ui.world;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Wires from the same card to the same card (one direction) drawn as one: the grouping, pure. Bundles of one pair of
 * cards (either direction) take lanes side by side. Keys need only {@code equals} and {@code hashCode}.
 */
final class WireBundles {

    private WireBundles() {}

    /** Wires that share their from and to; {@code lane} is the bundle's lane among those of its pair of cards. */
    record Bundle<T> (List<T> members, float lane) {}

    /** The items in bundles, in the order each bundle was first seen, members in the order they came. */
    static <T, K> List<Bundle<T>> group(final List<T> items, final Function<T, K> from, final Function<T, K> to) {
        final Map<List<K>, List<T>> directed = new LinkedHashMap<>();
        for (final T t : items) directed.computeIfAbsent(List.of(from.apply(t), to.apply(t)), k -> new ArrayList<>())
            .add(t);
        // Bundles per undirected pair, in first-seen order.
        final Map<Object, List<List<T>>> pairs = new LinkedHashMap<>();
        for (final Map.Entry<List<K>, List<T>> e : directed.entrySet()) {
            final K a = e.getKey()
                .get(0),
                b = e.getKey()
                    .get(1);
            pairs.computeIfAbsent(a.equals(b) ? List.of(a) : java.util.Set.of(a, b), k -> new ArrayList<>())
                .add(e.getValue());
        }
        final Map<List<T>, Float> lanes = new java.util.IdentityHashMap<>();
        for (final List<List<T>> pair : pairs.values())
            for (int j = 0; j < pair.size(); j++) lanes.put(pair.get(j), j - (pair.size() - 1) / 2f);
        final List<Bundle<T>> out = new ArrayList<>();
        for (final List<T> members : directed.values()) out.add(new Bundle<>(members, lanes.get(members)));
        return out;
    }
}
