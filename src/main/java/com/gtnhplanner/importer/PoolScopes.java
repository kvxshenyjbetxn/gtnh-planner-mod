package com.gtnhplanner.importer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

/** Production groups are resource scopes, separate from the pockets that place cards on the board. */
public record PoolScopes(Map<String, Group> groups, Map<String, String> memberships, Map<String, String> rootRules) {

    static final PoolScopes EMPTY = new PoolScopes(Map.of(), Map.of(), Map.of());

    record Group(String id, String name, String parent, Map<String, String> rules) {}

    interface Endpoint {

        String owner();

        String resource();

        boolean supply();
    }

    interface Local<T> {

        void connect(Group scope, String resource, @Nullable String rule, List<T> ports);
    }

    interface Loss<T> {

        void report(Group scope, String resource, String rule, List<T> ports, String reason);
    }

    /** The Share rules that forwarded this endpoint to the scope doing the matching. */
    List<Group> sharedFrom(final String owner, final String resource, final Group destination) {
        final List<Group> result = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        Group group = groups.get(memberships.getOrDefault(owner, ""));
        while (group != null && !group.id()
            .equals(destination.id()) && seen.add(group.id())) {
            if ("share".equals(
                group.rules()
                    .get(resource)))
                result.add(group);
            group = groups.get(group.parent());
        }
        return result;
    }

    /** Match a paired resource locally. A one-sided resource or a Share rises, and Import keeps a private supply. */
    <T extends Endpoint> void resolve(final List<T> endpoints, final Local<T> local, final Loss<T> loss) {
        final Map<String, Map<String, List<T>>> pools = new HashMap<>();
        for (final T end : endpoints)
            pools.computeIfAbsent(memberships.getOrDefault(end.owner(), ""), k -> new LinkedHashMap<>())
                .computeIfAbsent(end.resource(), k -> new ArrayList<>())
                .add(end);
        for (final Group scope : childFirst()) {
            final Map<String, List<T>> at = pools.getOrDefault(scope.id(), Map.of());
            final Set<String> resources = new LinkedHashSet<>(at.keySet());
            resources.addAll(
                scope.rules()
                    .keySet());
            for (final String resource : resources) {
                final List<T> ends = at.getOrDefault(resource, List.of());
                String rule = scope.rules()
                    .get(resource);
                if (rule != null && (ends.isEmpty() || resource.startsWith("power:")
                    || !("share".equals(rule) || "import".equals(rule)))) {
                    loss.report(
                        scope,
                        resource,
                        rule,
                        ends,
                        ends.isEmpty() ? "has no matching port" : "has no equivalent on this resource");
                    rule = null;
                }
                final boolean paired = ends.stream()
                    .anyMatch(Endpoint::supply)
                    && ends.stream()
                        .anyMatch(e -> !e.supply());
                if (!ends.isEmpty() && !scope.id()
                    .isEmpty() && ("share".equals(rule) || (rule == null && !paired))) {
                    pools.computeIfAbsent(scope.parent(), k -> new LinkedHashMap<>())
                        .computeIfAbsent(resource, k -> new ArrayList<>())
                        .addAll(ends);
                } else local.connect(scope, resource, rule, ends);
            }
        }
    }

    /** Invalid ancestry is reattached at the root, as on the website; malformed saves never loop. */
    private List<Group> childFirst() {
        final Map<String, List<Group>> children = new LinkedHashMap<>();
        for (final Group group : groups.values()) {
            String parent = group.parent(), cursor = parent;
            final Set<String> seen = new HashSet<>();
            seen.add(group.id());
            while (!cursor.isEmpty()) {
                final Group ancestor = groups.get(cursor);
                if (ancestor == null || !seen.add(cursor)) {
                    parent = "";
                    break;
                }
                cursor = ancestor.parent();
            }
            children.computeIfAbsent(parent, k -> new ArrayList<>())
                .add(new Group(group.id(), group.name(), parent, group.rules()));
        }
        final List<Group> order = new ArrayList<>();
        order.add(new Group("", "Plan", "", rootRules));
        for (int i = 0; i < order.size(); i++) order.addAll(
            children.getOrDefault(
                order.get(i)
                    .id(),
                List.of()));
        Collections.reverse(order);
        return order;
    }
}
