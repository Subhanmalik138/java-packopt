package com.subhanmalik.packopt;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackOptTest {

    private static Item item(String name, long weight, long value) {
        return new Item(name, weight, value);
    }

    // ------------------------------------------------------------- item

    @Test
    void itemRejectsBadFields() {
        assertThrows(IllegalArgumentException.class, () -> item(" ", 1, 1));
        assertThrows(IllegalArgumentException.class, () -> item("a", 0, 1));
        assertThrows(IllegalArgumentException.class, () -> item("a", -1, 1));
        assertThrows(IllegalArgumentException.class, () -> item("a", 1, -1));
        assertThrows(IllegalArgumentException.class, () -> new Item("a", 1, 1, 0));
    }

    // ----------------------------------------------------------- 0/1

    @Test
    void zeroOneClassicExample() {
        // Textbook case: capacity 50, best is 20+30 weight for 220 value.
        List<Item> items = List.of(item("a", 10, 60), item("b", 20, 100),
                item("c", 30, 120));
        Knapsack.Solution s = Knapsack.zeroOne(items, 50);
        assertEquals(220, s.totalValue());
        assertEquals(50, s.totalWeight());
        assertEquals(0, s.counts().get("a"));
        assertEquals(1, s.counts().get("b"));
        assertEquals(1, s.counts().get("c"));
    }

    @Test
    void zeroOneBeatsGreedyByDensity() {
        // Greedy takes a (density 6) then cannot fit b or c well: 60+... ;
        // the optimum skips a entirely.
        List<Item> items = List.of(item("a", 10, 60), item("b", 20, 100),
                item("c", 30, 120));
        assertTrue(Knapsack.zeroOne(items, 50).totalValue() > 160);
    }

    @Test
    void zeroOneNothingFits() {
        Knapsack.Solution s = Knapsack.zeroOne(List.of(item("big", 100, 5)), 10);
        assertEquals(0, s.totalValue());
        assertEquals(0, s.totalWeight());
        assertEquals(10, s.unusedCapacity());
    }

    @Test
    void zeroOneZeroCapacityAndZeroValue() {
        assertEquals(0, Knapsack.zeroOne(List.of(item("a", 1, 9)), 0).totalValue());
        Knapsack.Solution s = Knapsack.zeroOne(
                List.of(item("worthless", 1, 0), item("good", 1, 5)), 2);
        assertEquals(0, s.counts().get("worthless"));
        assertEquals(5, s.totalValue());
    }

    @Test
    void zeroOneTiePrefersEarlierItem() {
        Knapsack.Solution s = Knapsack.zeroOne(
                List.of(item("first", 5, 10), item("second", 5, 10)), 5);
        assertEquals(1, s.counts().get("first"));
        assertEquals(0, s.counts().get("second"));
    }

    @Test
    void zeroOneMatchesBruteForceOnRandomInputs() {
        Random rng = new Random(42);
        for (int trial = 0; trial < 60; trial++) {
            int n = 1 + rng.nextInt(14);
            List<Item> items = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                items.add(item("i" + i, 1 + rng.nextInt(20), rng.nextInt(30)));
            }
            long capacity = rng.nextInt(60);
            long brute = 0;
            for (int mask = 0; mask < (1 << n); mask++) {
                long w = 0;
                long v = 0;
                for (int i = 0; i < n; i++) {
                    if ((mask & (1 << i)) != 0) {
                        w += items.get(i).weight();
                        v += items.get(i).value();
                    }
                }
                if (w <= capacity) {
                    brute = Math.max(brute, v);
                }
            }
            Knapsack.Solution s = Knapsack.zeroOne(items, capacity);
            assertEquals(brute, s.totalValue(), "trial " + trial);
            assertTrue(s.totalWeight() <= capacity);
            long recountWeight = 0;
            long recountValue = 0;
            for (Item it : items) {
                int c = s.counts().get(it.name());
                assertTrue(c == 0 || c == 1);
                recountWeight += c * it.weight();
                recountValue += c * it.value();
            }
            assertEquals(s.totalWeight(), recountWeight);
            assertEquals(s.totalValue(), recountValue);
        }
    }

    @Test
    void duplicateNamesRejected() {
        assertThrows(IllegalArgumentException.class, () -> Knapsack.zeroOne(
                List.of(item("a", 1, 1), item("a", 2, 2)), 10));
    }

    @Test
    void hugeCapacityRefusedWithClearError() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> Knapsack.zeroOne(List.of(item("a", 1, 1)), 999_999_999L));
        assertTrue(e.getMessage().contains("too large"));
    }

    @Test
    void negativeCapacityRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> Knapsack.zeroOne(List.of(item("a", 1, 1)), -1));
    }

    // ---------------------------------------------------------- bounded

    @Test
    void boundedRespectsStock() {
        List<Item> items = List.of(new Item("can", 3, 10, 2),
                new Item("box", 5, 14, 5));
        Knapsack.Solution s = Knapsack.bounded(items, 15);
        // 2 cans + ... 2*3=6, remaining 9 fits one box: 34.
        // 3 boxes: 42. Best is 3 boxes.
        assertEquals(42, s.totalValue());
        assertEquals(3, s.counts().get("box"));
        assertTrue(s.counts().get("can") <= 2);
    }

    @Test
    void boundedWithQuantityOneEqualsZeroOne() {
        List<Item> items = List.of(item("a", 4, 9), item("b", 6, 13),
                item("c", 5, 11));
        assertEquals(Knapsack.zeroOne(items, 11).totalValue(),
                Knapsack.bounded(items, 11).totalValue());
    }

    // -------------------------------------------------------- unbounded

    @Test
    void unboundedRepeatsBestMix() {
        List<Item> items = List.of(item("a", 3, 10), item("b", 5, 14));
        Knapsack.Solution s = Knapsack.unbounded(items, 15);
        assertEquals(50, s.totalValue()); // five a's
        assertEquals(5, s.counts().get("a"));
        assertEquals(15, s.totalWeight());
    }

    @Test
    void unboundedMatchesBruteForce() {
        Random rng = new Random(7);
        for (int trial = 0; trial < 40; trial++) {
            List<Item> items = List.of(
                    item("a", 1 + rng.nextInt(9), rng.nextInt(15)),
                    item("b", 1 + rng.nextInt(9), rng.nextInt(15)),
                    item("c", 1 + rng.nextInt(9), rng.nextInt(15)));
            long capacity = rng.nextInt(40);
            long brute = 0;
            for (int x = 0; x * items.get(0).weight() <= capacity; x++) {
                for (int y = 0; y * items.get(1).weight() <= capacity; y++) {
                    for (int z = 0; z * items.get(2).weight() <= capacity; z++) {
                        long w = x * items.get(0).weight() + y * items.get(1).weight()
                                + z * items.get(2).weight();
                        if (w <= capacity) {
                            brute = Math.max(brute, x * items.get(0).value()
                                    + y * items.get(1).value() + z * items.get(2).value());
                        }
                    }
                }
            }
            Knapsack.Solution s = Knapsack.unbounded(items, capacity);
            assertEquals(brute, s.totalValue(), "trial " + trial);
            assertTrue(s.totalWeight() <= capacity);
        }
    }

    // ------------------------------------------------------- fractional

    @Test
    void fractionalTakesPartialLastItem() {
        List<Item> items = List.of(item("a", 10, 60), item("b", 20, 100),
                item("c", 30, 120));
        Knapsack.FractionalSolution s = Knapsack.fractional(items, 50);
        // All of a and b, then 20/30 of c: 60 + 100 + 80 = 240.
        assertEquals(240.0, s.totalValue(), 1e-9);
        assertEquals(50.0, s.totalWeight(), 1e-9);
        assertEquals(3, s.takes().size());
        assertEquals(2.0 / 3.0, s.takes().get(2).fraction(), 1e-9);
    }

    @Test
    void fractionalRespectsQuantityAndSkipsWorthless() {
        List<Item> items = List.of(new Item("gold", 10, 100, 1),
                new Item("sand", 10, 0, 100), new Item("rice", 10, 50, 5));
        Knapsack.FractionalSolution s = Knapsack.fractional(items, 100);
        assertEquals(350.0, s.totalValue(), 1e-9); // 1 gold + 5 rice
        assertTrue(s.takes().stream().noneMatch(t -> t.name().equals("sand")));
    }

    @Test
    void fractionalIsUpperBoundForZeroOne() {
        List<Item> items = List.of(item("a", 7, 13), item("b", 11, 19),
                item("c", 5, 9), item("d", 13, 22));
        assertTrue(Knapsack.fractional(items, 25).totalValue()
                >= Knapsack.zeroOne(items, 25).totalValue());
    }

    // ------------------------------------------------------- bin packing

    @Test
    void firstFitDecreasingPacksKnownCase() {
        List<Item> items = List.of(item("a", 6, 0), item("b", 6, 0),
                item("c", 5, 0), item("d", 5, 0));
        BinPacking.Packing p = BinPacking.firstFitDecreasing(items, 10);
        assertEquals(3, p.binCount()); // 6+? , 6+? , 5+5
        assertEquals(3, p.lowerBound()); // ceil(22/10)=3, two items > 5
        assertTrue(p.optimal()); // met the bound
        for (BinPacking.Bin bin : p.bins()) {
            assertTrue(bin.used() <= 10);
        }
    }

    @Test
    void bestFitDecreasingNeverWorseOnSample() {
        List<Item> items = List.of(
                new Item("x", 8, 0, 2), new Item("y", 5, 0, 2),
                new Item("z", 4, 0, 2), new Item("w", 2, 0, 4));
        int ffd = BinPacking.firstFitDecreasing(items, 10).binCount();
        int bfd = BinPacking.bestFitDecreasing(items, 10).binCount();
        // Total weight is 42, so 5 bins is the floor and both heuristics
        // reach it; exact confirms it is optimal.
        assertEquals(5, ffd);
        assertEquals(5, bfd);
        BinPacking.Packing exact = BinPacking.exact(items, 10);
        assertEquals(5, exact.binCount());
        assertTrue(exact.optimal());
    }

    @Test
    void exactFindsOptimumHeuristicsMiss() {
        // Classic FFD failure: capacity 10, FFD uses 4 bins, optimum is 3
        // (5+5, 4+4+2, 4+4+2 style rearrangements beat the greedy order).
        List<Item> items = List.of(
                item("a", 5, 0), item("b", 5, 0), item("c", 4, 0),
                item("d", 4, 0), item("e", 4, 0), item("f", 4, 0),
                item("g", 2, 0), item("h", 2, 0));
        BinPacking.Packing exact = BinPacking.exact(items, 10);
        assertEquals(3, exact.binCount());
        assertTrue(exact.optimal());
        long packed = exact.bins().stream().mapToLong(BinPacking.Bin::used).sum();
        assertEquals(30, packed);
    }

    @Test
    void exactMatchesBruteForceOnRandomInputs() {
        Random rng = new Random(99);
        for (int trial = 0; trial < 30; trial++) {
            int n = 1 + rng.nextInt(9);
            List<Item> items = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                items.add(item("i" + i, 1 + rng.nextInt(10), 0));
            }
            long capacity = 10;
            int brute = bruteBins(items, capacity);
            BinPacking.Packing p = BinPacking.exact(items, capacity);
            assertEquals(brute, p.binCount(), "trial " + trial);
            assertTrue(p.optimal());
            assertTrue(p.lowerBound() <= brute);
            int count = p.bins().stream().mapToInt(b -> b.items().size()).sum();
            assertEquals(n, count);
        }
    }

    private static int bruteBins(List<Item> items, long capacity) {
        int n = items.size();
        for (int k = 1; k <= n; k++) {
            if (canPack(items, 0, new long[k], capacity)) {
                return k;
            }
        }
        return n;
    }

    private static boolean canPack(List<Item> items, int index, long[] bins,
                                   long capacity) {
        if (index == items.size()) {
            return true;
        }
        for (int b = 0; b < bins.length; b++) {
            if (bins[b] + items.get(index).weight() <= capacity) {
                bins[b] += items.get(index).weight();
                if (canPack(items, index + 1, bins, capacity)) {
                    return true;
                }
                bins[b] -= items.get(index).weight();
                if (bins[b] == 0) {
                    break;
                }
            }
        }
        return false;
    }

    @Test
    void oversizedItemRejectedByName() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> BinPacking.firstFitDecreasing(List.of(item("piano", 500, 0)), 100));
        assertTrue(e.getMessage().contains("piano"));
    }

    @Test
    void exactCapEnforced() {
        List<Item> items = List.of(new Item("nail", 1, 0, 25));
        assertThrows(IllegalArgumentException.class,
                () -> BinPacking.exact(items, 10));
        // Heuristics still handle it.
        assertEquals(3, BinPacking.firstFitDecreasing(items, 10).binCount());
    }

    @Test
    void quantitiesExpandInBins() {
        BinPacking.Packing p = BinPacking.firstFitDecreasing(
                List.of(new Item("brick", 4, 0, 5)), 10);
        assertEquals(3, p.binCount()); // 2 + 2 + 1
        assertEquals(5, p.bins().stream().mapToInt(b -> b.items().size()).sum());
    }

    // --------------------------------------------------------------- CSV

    @Test
    void csvParsesHeaderCommentsAndQuotes() {
        List<Item> items = CsvItems.parse("""
                name,weight,value,quantity
                # warehouse export
                "cable, 2m",300,450,4

                tent,1500,900
                """);
        assertEquals(2, items.size());
        assertEquals("cable, 2m", items.get(0).name());
        assertEquals(4, items.get(0).quantity());
        assertEquals(1, items.get(1).quantity());
    }

    @Test
    void csvErrorsCarryLineNumbers() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> CsvItems.parse("ok,1,2\nbad,heavy,3\n"));
        assertTrue(e.getMessage().contains("line 2"));
        assertThrows(IllegalArgumentException.class,
                () -> CsvItems.parse("onlyname,1\n"));
        assertThrows(IllegalArgumentException.class,
                () -> CsvItems.parse("\"unterminated,1,2\n"));
        assertThrows(IllegalArgumentException.class, () -> CsvItems.parse("# nothing\n"));
    }

    @Test
    void csvDecimalWeightGetsScalingHint() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> CsvItems.parse("rice,1.5,10\n"));
        assertTrue(e.getMessage().contains("scale"));
    }

    @Test
    void jsonEscapesNames() {
        assertEquals("\"a\\\"b\\\\c\"", Json.quote("a\"b\\c"));
        assertEquals("42", Json.number(42.0));
        assertEquals("0.5", Json.number(0.5));
    }

    @Test
    void lowerBoundCountsBigItems() {
        // Three items over half a bin each need their own bin, even though
        // total weight would fit in two.
        List<Item> items = List.of(item("a", 6, 0), item("b", 6, 0), item("c", 6, 0));
        BinPacking.Packing p = BinPacking.firstFitDecreasing(items, 10);
        assertEquals(3, p.lowerBound());
        assertFalse(p.bins().isEmpty());
    }
}
