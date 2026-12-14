package com.subhanmalik.packopt;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Bin packing: fit every item into as few fixed-capacity bins as possible
 * (boxes, trucks, servers, disk volumes).
 *
 * <p>Three algorithms, because the honest answer depends on size:
 * <ul>
 *   <li><b>First-Fit Decreasing</b> — sort largest first, put each item in
 *       the first bin it fits. Fast, and within 11/9 of optimal.</li>
 *   <li><b>Best-Fit Decreasing</b> — same order, but choose the bin it
 *       fills most tightly. Usually ties or beats FFD, never guaranteed.</li>
 *   <li><b>Exact branch-and-bound</b> — proves the minimum for small loads
 *       (up to {@value #MAX_EXACT_ITEMS} units) and reports whether the
 *       proof finished, instead of dressing a heuristic up as optimal.</li>
 * </ul>
 *
 * <p>Every result carries a lower bound (total weight / capacity, and the
 * count of items over half a bin, each of which needs its own bin), so a
 * heuristic answer can be judged: bins == lower bound means optimal,
 * whatever algorithm produced it.
 */
public final class BinPacking {

    public static final int MAX_EXACT_ITEMS = 24;
    private static final long NODE_BUDGET = 2_000_000L;

    private BinPacking() {
    }

    public record Bin(List<String> items, long used, long capacity) {
        public long free() {
            return capacity - used;
        }

        public double fillPercent() {
            return capacity == 0 ? 100.0 : 100.0 * used / capacity;
        }
    }

    /**
     * @param optimal true only when proven: exact search finished, or the
     *                heuristic met the lower bound
     */
    public record Packing(String algorithm, List<Bin> bins, long capacity,
                          int lowerBound, boolean optimal) {
        public int binCount() {
            return bins.size();
        }
    }

    private record Unit(String name, long weight) {
    }

    public static Packing firstFitDecreasing(List<Item> items, long capacity) {
        return heuristic("first-fit-decreasing", items, capacity, false);
    }

    public static Packing bestFitDecreasing(List<Item> items, long capacity) {
        return heuristic("best-fit-decreasing", items, capacity, true);
    }

    private static Packing heuristic(String name, List<Item> items,
                                     long capacity, boolean bestFit) {
        List<Unit> units = units(items, capacity);
        List<List<Unit>> bins = new ArrayList<>();
        List<Long> remaining = new ArrayList<>();
        for (Unit unit : units) {
            int target = -1;
            for (int i = 0; i < bins.size(); i++) {
                if (remaining.get(i) >= unit.weight()
                        && (target < 0
                            || (bestFit && remaining.get(i) < remaining.get(target)))) {
                    target = i;
                    if (!bestFit) {
                        break;
                    }
                }
            }
            if (target < 0) {
                bins.add(new ArrayList<>());
                remaining.add(capacity);
                target = bins.size() - 1;
            }
            bins.get(target).add(unit);
            remaining.set(target, remaining.get(target) - unit.weight());
        }
        return finish(name, bins, capacity, lowerBound(units, capacity), false);
    }

    /**
     * Exact minimum via depth-first branch-and-bound over units sorted
     * largest first. Two prunings do most of the work: never open a new bin
     * when the current count already matches the best solution, and skip
     * bins with identical remaining space (symmetry — trying both explores
     * the same packing twice). The incumbent starts at the FFD answer, so
     * the search only has to beat or prove it.
     */
    public static Packing exact(List<Item> items, long capacity) {
        List<Unit> units = units(items, capacity);
        if (units.size() > MAX_EXACT_ITEMS) {
            throw new IllegalArgumentException(
                    "exact bin packing is capped at " + MAX_EXACT_ITEMS
                            + " units (got " + units.size()
                            + "); use first-fit or best-fit decreasing");
        }
        int bound = lowerBound(units, capacity);
        Packing incumbent = heuristic("exact", items, capacity, false);
        if (incumbent.binCount() == bound) {
            return new Packing("exact", incumbent.bins(), capacity, bound, true);
        }
        Search search = new Search(units, capacity, incumbent.binCount());
        search.run();
        if (search.bestAssignment == null) {
            // Nothing beat FFD. Optimal only if the search actually finished.
            return new Packing("exact", incumbent.bins(), capacity, bound,
                    search.completed);
        }
        List<List<Unit>> bins = new ArrayList<>();
        for (int i = 0; i < search.bestBins; i++) {
            bins.add(new ArrayList<>());
        }
        for (int i = 0; i < units.size(); i++) {
            bins.get(search.bestAssignment[i]).add(units.get(i));
        }
        return finish("exact", bins, capacity, bound, search.completed);
    }

    private static final class Search {
        private final List<Unit> units;
        private final long capacity;
        private final long[] remaining;
        private final int[] assignment;
        private int bestBins;
        private int[] bestAssignment;
        private long nodes;
        private boolean completed = true;

        Search(List<Unit> units, long capacity, int incumbentBins) {
            this.units = units;
            this.capacity = capacity;
            this.remaining = new long[Math.max(1, units.size())];
            this.assignment = new int[units.size()];
            this.bestBins = incumbentBins;
        }

        void run() {
            place(0, 0);
        }

        private void place(int index, int openBins) {
            if (index == units.size()) {
                if (openBins < bestBins) {
                    bestBins = openBins;
                    bestAssignment = assignment.clone();
                }
                return;
            }
            if (++nodes > NODE_BUDGET) {
                completed = false;
                return;
            }
            // Even a perfect finish cannot beat the incumbent from here if
            // the bins already open match it.
            if (openBins >= bestBins) {
                return;
            }
            Unit unit = units.get(index);
            long previousRemaining = -1;
            for (int bin = 0; bin < openBins; bin++) {
                if (remaining[bin] < unit.weight()
                        || remaining[bin] == previousRemaining) {
                    continue; // does not fit, or symmetric to the last bin tried
                }
                previousRemaining = remaining[bin];
                remaining[bin] -= unit.weight();
                assignment[index] = bin;
                place(index + 1, openBins);
                remaining[bin] += unit.weight();
                if (!completed) {
                    return;
                }
            }
            // Open a fresh bin, if that could still beat the incumbent.
            if (openBins + 1 < bestBins) {
                remaining[openBins] = capacity - unit.weight();
                assignment[index] = openBins;
                place(index + 1, openBins + 1);
            }
        }
    }

    // -------------------------------------------------------------- helpers

    /** Expands quantities, validates fit, sorts largest first (name breaks ties). */
    private static List<Unit> units(List<Item> items, long capacity) {
        Knapsack.requireCapacity(capacity);
        if (capacity == 0 && !items.isEmpty()) {
            throw new IllegalArgumentException("capacity must be positive to pack items");
        }
        List<Unit> units = new ArrayList<>();
        for (Item item : items) {
            if (item.weight() > capacity) {
                throw new IllegalArgumentException(
                        "item '" + item.name() + "' weighs " + item.weight()
                                + ", more than the bin capacity " + capacity
                                + "; it can never be packed");
            }
            for (int i = 0; i < item.quantity(); i++) {
                units.add(new Unit(item.name(), item.weight()));
            }
        }
        units.sort(Comparator.comparingLong(Unit::weight).reversed()
                .thenComparing(Unit::name));
        return units;
    }

    static int lowerBound(List<Unit> units, long capacity) {
        if (units.isEmpty()) {
            return 0;
        }
        long total = units.stream().mapToLong(Unit::weight).sum();
        int byWeight = (int) ((total + capacity - 1) / capacity);
        int bigItems = (int) units.stream()
                .filter(u -> u.weight() * 2 > capacity).count();
        return Math.max(byWeight, bigItems);
    }

    private static Packing finish(String name, List<List<Unit>> rawBins,
                                  long capacity, int bound, boolean proven) {
        List<Bin> bins = new ArrayList<>();
        for (List<Unit> raw : rawBins) {
            List<String> names = raw.stream().map(Unit::name).toList();
            long used = raw.stream().mapToLong(Unit::weight).sum();
            bins.add(new Bin(names, used, capacity));
        }
        boolean optimal = proven || bins.size() == bound;
        return new Packing(name, bins, capacity, bound, optimal);
    }
}
