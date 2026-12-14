package com.subhanmalik.packopt;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Knapsack solvers: pick the most valuable load that fits one capacity.
 *
 * <p>Four variants, because they answer four different real questions:
 * <ul>
 *   <li><b>0/1</b> — each item once (choose which projects fit a budget).</li>
 *   <li><b>bounded</b> — limited stock of each item (load a truck from a
 *       warehouse shelf).</li>
 *   <li><b>unbounded</b> — unlimited stock (fill a container with the best
 *       repeating mix).</li>
 *   <li><b>fractional</b> — items divisible (bulk cargo, bandwidth); greedy
 *       by density is provably optimal here, and only here.</li>
 * </ul>
 *
 * <p>The integral variants are exact dynamic programs over capacity, so
 * they are pseudo-polynomial: fast for realistic capacities, but the table
 * is {@code items x capacity}. A cell budget turns an accidental
 * {@code --capacity 999999999} into a clear error instead of an
 * {@code OutOfMemoryError}.
 *
 * <p>Ties are broken deterministically: an equal-value alternative never
 * replaces the incumbent, so earlier items in the input win and repeated
 * runs on the same input always return the same load.
 */
public final class Knapsack {

    /** Refuse DP tables larger than this many cells (~400 MB worst case). */
    static final long MAX_CELLS = 50_000_000L;

    private Knapsack() {
    }

    /** Result of an integral solve: counts per item name, in input order. */
    public record Solution(Map<String, Integer> counts, long totalWeight,
                           long totalValue, long capacity) {
        public long unusedCapacity() {
            return capacity - totalWeight;
        }
    }

    /** One line of a fractional solution; {@code fraction} is in (0, 1]. */
    public record FractionalTake(String name, double fraction,
                                 double weight, double value) {
    }

    public record FractionalSolution(List<FractionalTake> takes,
                                     double totalWeight, double totalValue,
                                     long capacity) {
    }

    // ---------------------------------------------------------------- 0/1

    public static Solution zeroOne(List<Item> items, long capacity) {
        requireCapacity(capacity);
        List<Item> units = expand(items, false);
        return solveIntegral(items, units, capacity);
    }

    // ------------------------------------------------------------- bounded

    public static Solution bounded(List<Item> items, long capacity) {
        requireCapacity(capacity);
        List<Item> units = expand(items, true);
        return solveIntegral(items, units, capacity);
    }

    /**
     * Expands quantities into individual units. Binary splitting would use
     * fewer rows, but plain expansion keeps reconstruction (and therefore
     * the reported counts) trivially correct; the cell budget still bounds
     * the total work.
     */
    private static List<Item> expand(List<Item> items, boolean useQuantity) {
        List<Item> units = new ArrayList<>();
        for (Item item : items) {
            int n = useQuantity ? item.quantity() : 1;
            for (int i = 0; i < n; i++) {
                units.add(new Item(item.name(), item.weight(), item.value(), 1));
            }
        }
        return units;
    }

    private static Solution solveIntegral(List<Item> originals,
                                          List<Item> units, long capacity) {
        int n = units.size();
        if (capacity > Integer.MAX_VALUE - 1L
                || (long) (n + 1) * (capacity + 1) > MAX_CELLS) {
            throw new IllegalArgumentException(
                    "problem too large for exact DP: " + n + " units x capacity "
                            + capacity + " exceeds the " + MAX_CELLS
                            + "-cell budget; scale weights down or split the load");
        }
        int cap = (int) capacity;
        // keep[i][c] = taking unit i is part of the best value for the
        // first i+1 units at capacity c. One boolean per cell is the price
        // of exact reconstruction without re-running the DP backwards.
        boolean[][] keep = new boolean[n][cap + 1];
        long[] prev = new long[cap + 1];
        for (int i = 0; i < n; i++) {
            Item unit = units.get(i);
            long[] cur = prev.clone();
            if (unit.weight() <= cap) {
                int w = (int) unit.weight();
                for (int c = w; c <= cap; c++) {
                    long with = prev[c - w] + unit.value();
                    if (with > cur[c]) { // strict: ties keep earlier items
                        cur[c] = with;
                        keep[i][c] = true;
                    }
                }
            }
            prev = cur;
        }
        Map<String, Integer> counts = emptyCounts(originals);
        long totalWeight = 0;
        int c = cap;
        for (int i = n - 1; i >= 0; i--) {
            if (keep[i][c]) {
                Item unit = units.get(i);
                counts.merge(unit.name(), 1, Integer::sum);
                totalWeight += unit.weight();
                c -= (int) unit.weight();
            }
        }
        return new Solution(counts, totalWeight, prev[cap], capacity);
    }

    // ----------------------------------------------------------- unbounded

    public static Solution unbounded(List<Item> items, long capacity) {
        requireCapacity(capacity);
        if (capacity > Integer.MAX_VALUE - 1L || capacity + 1 > MAX_CELLS) {
            throw new IllegalArgumentException(
                    "capacity " + capacity + " exceeds the " + MAX_CELLS
                            + "-cell budget; scale weights down");
        }
        int cap = (int) capacity;
        long[] best = new long[cap + 1];
        int[] choice = new int[cap + 1];
        java.util.Arrays.fill(choice, -1);
        for (int c = 1; c <= cap; c++) {
            best[c] = best[c - 1];
            choice[c] = choice[c - 1] == -2 ? -1 : -2; // -2: carried over
            for (int i = 0; i < items.size(); i++) {
                Item item = items.get(i);
                if (item.value() == 0 || item.weight() > c) {
                    continue;
                }
                long with = best[c - (int) item.weight()] + item.value();
                if (with > best[c]) {
                    best[c] = with;
                    choice[c] = i;
                }
            }
        }
        Map<String, Integer> counts = emptyCounts(items);
        long totalWeight = 0;
        int c = cap;
        while (c > 0) {
            int pick = choice[c];
            if (pick >= 0) {
                Item item = items.get(pick);
                counts.merge(item.name(), 1, Integer::sum);
                totalWeight += item.weight();
                c -= (int) item.weight();
            } else {
                c--; // carried-over cell: step down to where a choice was made
            }
        }
        return new Solution(counts, totalWeight, best[cap], capacity);
    }

    // ---------------------------------------------------------- fractional

    public static FractionalSolution fractional(List<Item> items, long capacity) {
        requireCapacity(capacity);
        List<Item> sorted = new ArrayList<>(items);
        sorted.sort(Comparator.comparingDouble(Item::density).reversed()
                .thenComparing(Item::name));
        List<FractionalTake> takes = new ArrayList<>();
        double remaining = capacity;
        double totalWeight = 0;
        double totalValue = 0;
        for (Item item : sorted) {
            if (remaining <= 0) {
                break;
            }
            if (item.value() == 0) {
                continue; // never worth space, even free space
            }
            // Bounded by stock: quantity units, the last possibly partial.
            double availableWeight = (double) item.weight() * item.quantity();
            double takeWeight = Math.min(availableWeight, remaining);
            double fraction = takeWeight / item.weight();
            double takeValue = fraction * item.value();
            takes.add(new FractionalTake(item.name(), fraction, takeWeight, takeValue));
            remaining -= takeWeight;
            totalWeight += takeWeight;
            totalValue += takeValue;
        }
        return new FractionalSolution(takes, totalWeight, totalValue, capacity);
    }

    // -------------------------------------------------------------- helpers

    private static Map<String, Integer> emptyCounts(List<Item> items) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Item item : items) {
            if (counts.put(item.name(), 0) != null) {
                throw new IllegalArgumentException(
                        "duplicate item name '" + item.name()
                                + "'; merge the rows and add their quantities");
            }
        }
        return counts;
    }

    static void requireCapacity(long capacity) {
        if (capacity < 0) {
            throw new IllegalArgumentException(
                    "capacity must not be negative, got " + capacity);
        }
    }
}
