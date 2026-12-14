package com.subhanmalik.packopt;

/**
 * One kind of thing that can be packed.
 *
 * <p>Weights and values are integers on purpose. Real packing inputs arrive
 * in grams, cents, kilobytes or minutes; scaling to integers keeps the DP
 * tables exact and avoids the classic "0.1 + 0.2 != 0.3" capacity bug where
 * a load that should fit is rejected. Callers scale decimals themselves
 * (e.g. kilograms to grams) and the solver never guesses a scale.
 *
 * @param name     unique, non-blank label
 * @param weight   weight of one unit, must be positive
 * @param value    value of one unit, must not be negative (zero is allowed:
 *                 the item is simply never worth taking)
 * @param quantity how many units exist, at least 1
 */
public record Item(String name, long weight, long value, int quantity) {

    public Item {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("item name must not be blank");
        }
        name = name.trim();
        if (weight <= 0) {
            throw new IllegalArgumentException(
                    "item '" + name + "': weight must be positive, got " + weight);
        }
        if (value < 0) {
            throw new IllegalArgumentException(
                    "item '" + name + "': value must not be negative, got " + value);
        }
        if (quantity < 1) {
            throw new IllegalArgumentException(
                    "item '" + name + "': quantity must be at least 1, got " + quantity);
        }
    }

    public Item(String name, long weight, long value) {
        this(name, weight, value, 1);
    }

    /** Value per unit weight; only used for ordering, never for decisions. */
    public double density() {
        return (double) value / (double) weight;
    }
}
