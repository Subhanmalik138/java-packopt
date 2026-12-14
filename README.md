# PackOpt — Knapsack & Bin-Packing Optimizer CLI

A zero-dependency Java 17 command-line tool that answers the two packing
questions that show up everywhere — loading trucks, choosing projects for a
budget, placing containers on servers, filling backup volumes:

1. **Knapsack:** given one capacity, which load is worth the most?
2. **Bin packing:** given fixed-size bins, how few bins hold everything?

Both are NP-hard, so the interesting part is not pretending otherwise: the
integral knapsack modes are exact dynamic programs with a guard rail
against absurd capacities, bin packing offers two fast heuristics plus an
exact branch-and-bound for small loads, and every bin-packing answer
carries a lower bound so you can see how good it actually is.

## Quick start

```bash
./build.sh
java -jar out/packopt.jar demo
```

```
Demo cargo, truck capacity 60:
  toolkit                  x 1    weight 12     value 40
  medical-kit              x 1    weight 8      value 35
  rations                  x 2    weight 20     value 60
  tent                     x 1    weight 15     value 45
  radio                    x 1    weight 4      value 25
Total weight 59 of 60, total value 205

Same cargo into 30-capacity crates:
6 crates (lower bound 6, proven optimal)
  crate 1   100.0% full: generator
  crate 2    96.7% full: water-tank, radio
  crate 3    90.0% full: tent, toolkit
  crate 4   100.0% full: rations, rations, rations
  crate 5   100.0% full: rations, rations, rations
  crate 6    26.7% full: medical-kit
```

## Input

CSV, one item kind per row. The header is optional, `#` lines are
comments, and quoted names may contain commas:

```csv
name,weight,value,quantity
generator,30,90,1
rations,10,30,6
"cable, 2m",3,12,4
```

Weights and values are whole numbers. That is deliberate: scale decimals
yourself (kilograms to grams, dollars to cents) and the solver stays exact
instead of deciding that `0.1 + 0.2` does not fit in `0.3`.

## Commands

```bash
# Most valuable load for one truck (bounded = limited stock per item)
java -jar out/packopt.jar knapsack --capacity 60 --mode bounded examples/cargo.csv

# Modes: 01 (each item once), bounded, unbounded (unlimited stock),
# fractional (divisible items; greedy by density is optimal only here)
java -jar out/packopt.jar knapsack --capacity 50 --mode fractional examples/cargo.csv

# Fewest crates: ffd / bfd heuristics, exact proof for up to 24 units,
# or all three side by side
java -jar out/packopt.jar bins --capacity 30 --algo all examples/cargo.csv

# stdin works too, and every command has --json
cat examples/cargo.csv | java -jar out/packopt.jar knapsack --capacity 60 --json -
```

Exit codes: `0` success, `1` bad input or unsolvable problem (the message
names the offending line or item), `2` usage error.

## Design decisions

- **Exact where it is affordable, honest where it is not.** 0/1, bounded
  and unbounded knapsack are DP over capacity — pseudo-polynomial, so a
  50-million-cell budget converts `--capacity 999999999` into a clear
  error with a scaling hint instead of an `OutOfMemoryError`.
- **Bin packing reports a lower bound** (total weight ÷ capacity, and the
  count of items over half a bin, each of which needs its own bin). When a
  heuristic meets the bound, the answer is proven optimal no matter which
  algorithm found it; when it does not, you can see the gap.
- **Exact bin packing is branch-and-bound**, seeded with the
  First-Fit-Decreasing answer, with symmetry pruning (bins with identical
  remaining space are tried once) and a node budget. If the budget runs
  out, the result says so (`optimal: false`) instead of dressing a
  heuristic up as a proof. Capped at 24 units; heuristics have no cap.
- **Deterministic ties.** Equal-value alternatives never replace the
  incumbent, so earlier input rows win and the same input always produces
  the same load — diffable output, stable tests.
- **Zero dependencies.** CSV parsing, JSON output and all solvers are
  hand-rolled on the JDK 17 standard library; JUnit is test-only.

## Tests

```bash
./build.sh test
```

29 JUnit tests, including brute-force cross-checks: the 0/1 solver against
exhaustive subset search and the exact bin packer against exhaustive
assignment search on seeded random inputs, plus the classic cases where
greedy-by-density and First-Fit Decreasing are provably wrong.

## Project layout

```
src/main/java/com/subhanmalik/packopt/
  Item.java        validated item record (integer weight/value/quantity)
  Knapsack.java    0/1, bounded, unbounded, fractional solvers
  BinPacking.java  FFD, BFD, exact branch-and-bound, lower bounds
  CsvItems.java    CSV input with line-numbered errors
  Json.java        minimal JSON escaping
  Main.java        CLI: knapsack / bins / demo, --json, exit codes
src/test/java/com/subhanmalik/packopt/
  PackOptTest.java
examples/cargo.csv
```

## Tech stack

Java 17, JDK standard library only, JUnit 5 (tests). MIT licensed.
