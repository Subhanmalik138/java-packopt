package com.subhanmalik.packopt;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads items from CSV: {@code name,weight,value[,quantity]}.
 *
 * <p>A header row is optional and detected by name, blank lines and
 * {@code #} comments are skipped, and quoted fields may contain commas
 * ({@code "cable, 2m",300,450,4}). Errors carry the line number, because
 * "invalid input" on a 500-row warehouse export helps nobody.
 */
public final class CsvItems {

    private CsvItems() {
    }

    public static List<Item> parse(String text) {
        List<Item> items = new ArrayList<>();
        String[] lines = text.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            List<String> fields = splitLine(line, i + 1);
            if (isHeader(fields)) {
                continue;
            }
            if (fields.size() < 3 || fields.size() > 4) {
                throw new IllegalArgumentException(
                        "line " + (i + 1) + ": expected name,weight,value[,quantity], got "
                                + fields.size() + " fields");
            }
            try {
                long weight = Long.parseLong(fields.get(1).trim());
                long value = Long.parseLong(fields.get(2).trim());
                int quantity = fields.size() == 4
                        ? Integer.parseInt(fields.get(3).trim()) : 1;
                items.add(new Item(fields.get(0), weight, value, quantity));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(
                        "line " + (i + 1) + ": weight, value and quantity must be "
                                + "whole numbers (scale decimals first, e.g. kg to g): "
                                + line);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("line " + (i + 1) + ": " + e.getMessage());
            }
        }
        if (items.isEmpty()) {
            throw new IllegalArgumentException("no items found in input");
        }
        return items;
    }

    private static boolean isHeader(List<String> fields) {
        return fields.size() >= 3
                && fields.get(0).trim().equalsIgnoreCase("name")
                && fields.get(1).trim().equalsIgnoreCase("weight");
    }

    /** Splits one CSV line, honouring double-quoted fields and "" escapes. */
    static List<String> splitLine(String line, int lineNumber) {
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(ch);
                }
            } else if (ch == '"') {
                inQuotes = true;
            } else if (ch == ',') {
                fields.add(field.toString());
                field.setLength(0);
            } else {
                field.append(ch);
            }
        }
        if (inQuotes) {
            throw new IllegalArgumentException(
                    "line " + lineNumber + ": unterminated quoted field");
        }
        fields.add(field.toString());
        return fields;
    }
}
