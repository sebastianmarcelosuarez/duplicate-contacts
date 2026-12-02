package com.contacts.dedup;

import java.util.ArrayList;
import java.util.List;

/**
 * Minimal RFC-4180 style CSV helpers (quoted fields, escaped quotes, commas inside quotes).
 * Limitation: works line by line, so quoted fields containing line breaks are not supported.
 * In production, prefer a library such as Apache Commons CSV.
 */
public final class CsvSupport {

    private CsvSupport() {}

    public static List<String> parseLine(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cur.append(ch);
                }
            } else if (ch == '"') {
                inQuotes = true;
            } else if (ch == ',') {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        if (inQuotes) throw new IllegalArgumentException("unterminated quoted field");
        out.add(cur.toString());
        return out;
    }

    public static String escape(String v) {
        if (v.contains(",") || v.contains("\"") || v.contains("\n")) {
            return "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }

    public static String toCsv(List<List<String>> rows) {
        StringBuilder sb = new StringBuilder();
        for (List<String> row : rows) {
            sb.append(String.join(",", row.stream().map(CsvSupport::escape).toList())).append('\n');
        }
        return sb.toString();
    }

    public static String stripBom(String s) {
        return s.startsWith("﻿") ? s.substring(1) : s;
    }
}
