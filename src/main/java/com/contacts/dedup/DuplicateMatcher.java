package com.contacts.dedup;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Groups contacts that are the same person.
 *
 * Rule: two contacts match if they share a normalized email OR phone AND their names are
 * compatible. Two groups are only joined if EVERY name in one is compatible with every name
 * in the other, so a bridge row ("J. Ruiz") can't chain "Javier Ruiz" and "Juan Ruiz".
 * Email evidence is applied before phone evidence (stronger signal first).
 *
 * Uncertain cases are never merged; they are returned as review messages for a human.
 */
public final class DuplicateMatcher {

    public record MatchResult(List<List<Contact>> groups, List<String> review) {}

    private DuplicateMatcher() {}

    public static MatchResult match(List<Contact> contacts) {
        int n = contacts.size();
        UnionFind uf = new UnionFind(n);
        Map<Integer, List<Integer>> members = new HashMap<>();
        for (int i = 0; i < n; i++) members.put(i, new ArrayList<>(List.of(i)));

        // Blocking: only compare contacts that share an email or phone.
        // TreeMap: deterministic order, and "E:" sorts before "P:" so email is applied first.
        Map<String, List<Integer>> buckets = new TreeMap<>();
        for (int i = 0; i < n; i++) {
            Contact c = contacts.get(i);
            if (!c.email().isEmpty()) buckets.computeIfAbsent("E:" + c.email(), k -> new ArrayList<>()).add(i);
            if (!c.phone().isEmpty()) buckets.computeIfAbsent("P:" + c.phone(), k -> new ArrayList<>()).add(i);
        }

        List<String> review = new ArrayList<>();
        Set<String> reviewedPairs = new HashSet<>();

        for (Map.Entry<String, List<Integer>> e : buckets.entrySet()) {
            String what = e.getKey().startsWith("E:") ? "email" : "phone";
            List<Integer> idx = e.getValue();
            for (int a = 0; a < idx.size(); a++) {
                for (int b = a + 1; b < idx.size(); b++) {
                    int ia = idx.get(a), ib = idx.get(b);
                    int ra = uf.find(ia), rb = uf.find(ib);
                    if (ra == rb) continue;
                    Contact x = contacts.get(ia), y = contacts.get(ib);

                    if (!ContactNormalizer.namesCompatible(x.name(), y.name())) {
                        if (reviewedPairs.add(pairKey(x, y))) {
                            review.add("ids " + x.id() + " & " + y.id() + ": share " + what
                                    + " but names differ ('" + x.name() + "' vs '" + y.name() + "') - kept separate");
                        }
                    } else if (!groupsCompatible(contacts, members.get(ra), members.get(rb))) {
                        if (reviewedPairs.add(pairKey(x, y))) {
                            review.add("ids " + x.id() + " & " + y.id() + ": share " + what
                                    + " but merging would join incompatible names " + names(contacts, members.get(ra))
                                    + " + " + names(contacts, members.get(rb)) + " - kept separate");
                        }
                    } else {
                        int root = uf.union(ra, rb);
                        int other = root == ra ? rb : ra;
                        members.get(root).addAll(members.remove(other));
                    }
                }
            }
        }

        // Possible duplicates: compatible names but no shared contact data -> human decision.
        // O(n^2): fine for an address-book sample; for large files block by surname first.
        for (int a = 0; a < n; a++) {
            for (int b = a + 1; b < n; b++) {
                Contact x = contacts.get(a), y = contacts.get(b);
                if (uf.find(a) != uf.find(b) && ContactNormalizer.namesCompatible(x.name(), y.name())
                        && reviewedPairs.add(pairKey(x, y))) {
                    review.add("ids " + x.id() + " & " + y.id() + ": similar names ('" + x.name() + "' / '"
                            + y.name() + "', " + x.city() + " / " + y.city() + ") but no shared email/phone - kept separate");
                }
            }
        }

        List<List<Contact>> groups = new ArrayList<>();
        for (List<Integer> m : members.values()) {
            List<Contact> g = new ArrayList<>(m.stream().map(contacts::get).toList());
            g.sort(Comparator.comparingInt(Contact::id));
            groups.add(g);
        }
        groups.sort(Comparator.comparingInt(g -> g.get(0).id()));
        return new MatchResult(groups, review);
    }

    /** Two groups may be joined only if every name in one is compatible with every name in the other. */
    static boolean groupsCompatible(List<Contact> contacts, List<Integer> g1, List<Integer> g2) {
        for (int a : g1) {
            for (int b : g2) {
                if (!ContactNormalizer.namesCompatible(contacts.get(a).name(), contacts.get(b).name())) return false;
            }
        }
        return true;
    }

    private static String pairKey(Contact x, Contact y) {
        return Math.min(x.id(), y.id()) + "-" + Math.max(x.id(), y.id());
    }

    private static List<String> names(List<Contact> contacts, List<Integer> group) {
        return group.stream().map(i -> contacts.get(i).name()).toList();
    }

    /** Disjoint-set with path halving; the smaller index becomes the root. */
    static final class UnionFind {
        private final int[] parent;

        UnionFind(int n) {
            parent = new int[n];
            for (int i = 0; i < n; i++) parent[i] = i;
        }

        int find(int x) {
            while (parent[x] != x) {
                parent[x] = parent[parent[x]];
                x = parent[x];
            }
            return x;
        }

        /** Joins the two sets and returns the new root. */
        int union(int a, int b) {
            int ra = find(a), rb = find(b);
            if (ra == rb) return ra;
            int root = Math.min(ra, rb);
            parent[Math.max(ra, rb)] = root;
            return root;
        }
    }
}
