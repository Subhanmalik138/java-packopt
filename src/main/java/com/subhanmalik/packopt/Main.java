package com.subhanmalik.packopt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * PackOpt CLI.
 *
 * <pre>
 *   packopt knapsack --capacity 50 [--mode 01|bounded|unbounded|fractional]
 *                    [--json] [items.csv | -]
 *   packopt bins     --capacity 100 [--algo ffd|bfd|exact|all]
 *                    [--json] [items.csv | -]
 *   packopt demo
 * </pre>
 *
 * Input is CSV ({@code name,weight,value[,quantity]}); omit the file or
 * pass {@code -} to read stdin. Exit codes: 0 success, 1 bad input or
 * unsolvable problem, 2 usage error.
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        int code;
        try {
            code = run(args);
        } catch (IllegalArgumentException e) {
            System.err.println("error: " + e.getMessage());
            code = 1;
        } catch (IOException e) {
            System.err.println("error: " + e.getMessage());
            code = 1;
        }
        if (code != 0) {
            System.exit(code);
        }
    }

    static int run(String[] args) throws IOException {
        if (args.length == 0) {
            usage();
            return 2;
        }
        return switch (args[0]) {
            case "knapsack" -> knapsack(args);
            case "bins" -> bins(args);
            case "demo" -> demo();
            case "--help", "-h", "help" -> {
                usage();
                yield 0;
            }
            default -> {
                System.err.println("unknown command: " + args[0]);
                usage();
                yield 2;
            }
        };
    }

    // ------------------------------------------------------------ commands

    private static int knapsack(String[] args) throws IOException {
        Options opts = Options.parse(args);
        List<Item> items = readItems(opts.file);
        if (opts.mode.equals("fractional")) {
            Knapsack.FractionalSolution s = Knapsack.fractional(items, opts.capacity);
            if (opts.json) {
                System.out.println(fractionalJson(s));
            } else {
                System.out.printf("Fractional knapsack, capacity %d%n", s.capacity());
                for (Knapsack.FractionalTake take : s.takes()) {
                    System.out.printf("  %-24s x %-6s weight %-10s value %s%n",
                            take.name(), trim(take.fraction()),
                            trim(take.weight()), trim(take.value()));
                }
                System.out.printf("Total weight %s of %d, total value %s%n",
                        trim(s.totalWeight()), s.capacity(), trim(s.totalValue()));
            }
            return 0;
        }
        Knapsack.Solution s = switch (opts.mode) {
            case "01" -> Knapsack.zeroOne(items, opts.capacity);
            case "bounded" -> Knapsack.bounded(items, opts.capacity);
            case "unbounded" -> Knapsack.unbounded(items, opts.capacity);
            default -> throw new IllegalArgumentException(
                    "unknown --mode '" + opts.mode
                            + "' (expected 01, bounded, unbounded or fractional)");
        };
        if (opts.json) {
            System.out.println(solutionJson(opts.mode, s));
        } else {
            System.out.printf("Knapsack (%s), capacity %d%n", opts.mode, s.capacity());
            printCounts(items, s.counts());
            System.out.printf("Total weight %d of %d (%d unused), total value %d%n",
                    s.totalWeight(), s.capacity(), s.unusedCapacity(), s.totalValue());
        }
        return 0;
    }

    private static int bins(String[] args) throws IOException {
        Options opts = Options.parse(args);
        List<Item> items = readItems(opts.file);
        List<BinPacking.Packing> packings = switch (opts.algo) {
            case "ffd" -> List.of(BinPacking.firstFitDecreasing(items, opts.capacity));
            case "bfd" -> List.of(BinPacking.bestFitDecreasing(items, opts.capacity));
            case "exact" -> List.of(BinPacking.exact(items, opts.capacity));
            case "all" -> List.of(
                    BinPacking.firstFitDecreasing(items, opts.capacity),
                    BinPacking.bestFitDecreasing(items, opts.capacity),
                    BinPacking.exact(items, opts.capacity));
            default -> throw new IllegalArgumentException(
                    "unknown --algo '" + opts.algo + "' (expected ffd, bfd, exact or all)");
        };
        if (opts.json) {
            StringBuilder out = new StringBuilder("[");
            for (int i = 0; i < packings.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                out.append(packingJson(packings.get(i)));
            }
            System.out.println(out.append(']'));
        } else {
            for (BinPacking.Packing p : packings) {
                System.out.printf("%s: %d bins (lower bound %d%s), capacity %d%n",
                        p.algorithm(), p.binCount(), p.lowerBound(),
                        p.optimal() ? ", proven optimal" : "", p.capacity());
                for (int i = 0; i < p.bins().size(); i++) {
                    BinPacking.Bin bin = p.bins().get(i);
                    System.out.printf("  bin %-3d %5.1f%% full (%d/%d): %s%n",
                            i + 1, bin.fillPercent(), bin.used(), bin.capacity(),
                            String.join(", ", bin.items()));
                }
            }
        }
        return 0;
    }

    private static int demo() {
        List<Item> cargo = List.of(
                new Item("generator", 30, 90),
                new Item("water-tank", 25, 70),
                new Item("toolkit", 12, 40),
                new Item("medical-kit", 8, 35),
                new Item("rations", 10, 30, 6),
                new Item("tent", 15, 45),
                new Item("radio", 4, 25));
        System.out.println("Demo cargo, truck capacity 60:");
        Knapsack.Solution s = Knapsack.bounded(cargo, 60);
        printCounts(cargo, s.counts());
        System.out.printf("Total weight %d of %d, total value %d%n%n",
                s.totalWeight(), s.capacity(), s.totalValue());
        System.out.println("Same cargo into 30-capacity crates:");
        BinPacking.Packing p = BinPacking.exact(cargo, 30);
        System.out.printf("%d crates (lower bound %d%s)%n",
                p.binCount(), p.lowerBound(), p.optimal() ? ", proven optimal" : "");
        for (int i = 0; i < p.bins().size(); i++) {
            BinPacking.Bin bin = p.bins().get(i);
            System.out.printf("  crate %-3d %5.1f%% full: %s%n",
                    i + 1, bin.fillPercent(), String.join(", ", bin.items()));
        }
        return 0;
    }

    // -------------------------------------------------------------- output

    private static void printCounts(List<Item> items, Map<String, Integer> counts) {
        for (Item item : items) {
            int n = counts.getOrDefault(item.name(), 0);
            if (n > 0) {
                System.out.printf("  %-24s x %-4d weight %-6d value %d%n",
                        item.name(), n, item.weight() * n, item.value() * n);
            }
        }
    }

    private static String solutionJson(String mode, Knapsack.Solution s) {
        StringBuilder out = new StringBuilder();
        out.append("{\"mode\":").append(Json.quote(mode))
                .append(",\"capacity\":").append(s.capacity())
                .append(",\"totalWeight\":").append(s.totalWeight())
                .append(",\"totalValue\":").append(s.totalValue())
                .append(",\"unusedCapacity\":").append(s.unusedCapacity())
                .append(",\"items\":[");
        boolean first = true;
        for (Map.Entry<String, Integer> e : s.counts().entrySet()) {
            if (e.getValue() == 0) {
                continue;
            }
            if (!first) {
                out.append(',');
            }
            first = false;
            out.append("{\"name\":").append(Json.quote(e.getKey()))
                    .append(",\"count\":").append(e.getValue()).append('}');
        }
        return out.append("]}").toString();
    }

    private static String fractionalJson(Knapsack.FractionalSolution s) {
        StringBuilder out = new StringBuilder();
        out.append("{\"mode\":\"fractional\",\"capacity\":").append(s.capacity())
                .append(",\"totalWeight\":").append(Json.number(s.totalWeight()))
                .append(",\"totalValue\":").append(Json.number(s.totalValue()))
                .append(",\"items\":[");
        for (int i = 0; i < s.takes().size(); i++) {
            Knapsack.FractionalTake t = s.takes().get(i);
            if (i > 0) {
                out.append(',');
            }
            out.append("{\"name\":").append(Json.quote(t.name()))
                    .append(",\"fraction\":").append(Json.number(t.fraction()))
                    .append(",\"weight\":").append(Json.number(t.weight()))
                    .append(",\"value\":").append(Json.number(t.value())).append('}');
        }
        return out.append("]}").toString();
    }

    private static String packingJson(BinPacking.Packing p) {
        StringBuilder out = new StringBuilder();
        out.append("{\"algorithm\":").append(Json.quote(p.algorithm()))
                .append(",\"capacity\":").append(p.capacity())
                .append(",\"binCount\":").append(p.binCount())
                .append(",\"lowerBound\":").append(p.lowerBound())
                .append(",\"optimal\":").append(p.optimal())
                .append(",\"bins\":[");
        for (int i = 0; i < p.bins().size(); i++) {
            BinPacking.Bin bin = p.bins().get(i);
            if (i > 0) {
                out.append(',');
            }
            out.append("{\"used\":").append(bin.used())
                    .append(",\"free\":").append(bin.free())
                    .append(",\"items\":[");
            for (int j = 0; j < bin.items().size(); j++) {
                if (j > 0) {
                    out.append(',');
                }
                out.append(Json.quote(bin.items().get(j)));
            }
            out.append("]}");
        }
        return out.append("]}").toString();
    }

    private static String trim(double value) {
        return Json.number(Math.round(value * 1000.0) / 1000.0);
    }

    // --------------------------------------------------------------- input

    private static List<Item> readItems(String file) throws IOException {
        String text = (file == null || file.equals("-"))
                ? new String(System.in.readAllBytes(), StandardCharsets.UTF_8)
                : Files.readString(Path.of(file), StandardCharsets.UTF_8);
        return CsvItems.parse(text);
    }

    private static void usage() {
        System.err.println("""
                PackOpt — knapsack and bin-packing optimizer

                Usage:
                  packopt knapsack --capacity N [--mode 01|bounded|unbounded|fractional] [--json] [items.csv|-]
                  packopt bins     --capacity N [--algo ffd|bfd|exact|all] [--json] [items.csv|-]
                  packopt demo

                Input CSV: name,weight,value[,quantity]  (header optional, # comments allowed)
                Weights and values are whole numbers; scale decimals first (kg -> g).""");
    }

    private static final class Options {
        long capacity = -1;
        String mode = "01";
        String algo = "ffd";
        boolean json;
        String file;

        static Options parse(String[] args) {
            Options opts = new Options();
            for (int i = 1; i < args.length; i++) {
                String arg = args[i];
                switch (arg) {
                    case "--capacity" -> opts.capacity = parseLong(args, ++i, arg);
                    case "--mode" -> opts.mode = value(args, ++i, arg);
                    case "--algo" -> opts.algo = value(args, ++i, arg);
                    case "--json" -> opts.json = true;
                    default -> {
                        if (arg.startsWith("--capacity=")) {
                            opts.capacity = Long.parseLong(arg.substring(11));
                        } else if (arg.startsWith("--mode=")) {
                            opts.mode = arg.substring(7);
                        } else if (arg.startsWith("--algo=")) {
                            opts.algo = arg.substring(7);
                        } else if (arg.startsWith("-") && !arg.equals("-")) {
                            throw new IllegalArgumentException("unknown option: " + arg);
                        } else if (opts.file == null) {
                            opts.file = arg;
                        } else {
                            throw new IllegalArgumentException(
                                    "unexpected extra argument: " + arg);
                        }
                    }
                }
            }
            if (opts.capacity < 0) {
                throw new IllegalArgumentException("--capacity N is required");
            }
            return opts;
        }

        private static String value(String[] args, int i, String flag) {
            if (i >= args.length) {
                throw new IllegalArgumentException(flag + " needs a value");
            }
            return args[i];
        }

        private static long parseLong(String[] args, int i, String flag) {
            try {
                return Long.parseLong(value(args, i, flag));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(flag + " must be a whole number");
            }
        }
    }
}
