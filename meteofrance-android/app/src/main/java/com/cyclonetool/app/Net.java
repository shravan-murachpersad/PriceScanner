package com.cyclonetool.app;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Plain-Java helpers shared by the app (no Android dependencies, easy to test). */
final class Net {
    private Net() {}

    /** ROT13 on letters only; digits and symbols are left unchanged. */
    static String rot13(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (char ch : s.toCharArray()) {
            if (ch >= 'a' && ch <= 'z') sb.append((char) ('a' + (ch - 'a' + 13) % 26));
            else if (ch >= 'A' && ch <= 'Z') sb.append((char) ('A' + (ch - 'A' + 13) % 26));
            else sb.append(ch);
        }
        return sb.toString();
    }

    static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
        }
        return sb.toString();
    }

    private static String indent(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append("  ");
        return sb.toString();
    }

    /** Minimal JSON indenter (no external libraries). */
    static String prettyJson(String json) {
        if (json == null || json.trim().isEmpty()) return "(empty body)";
        String t = json.trim();
        if (!(t.startsWith("{") || t.startsWith("["))) return json;
        StringBuilder sb = new StringBuilder();
        int level = 0;
        boolean inStr = false;
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if (ch == '"' && (i == 0 || t.charAt(i - 1) != '\\')) inStr = !inStr;
            if (inStr) { sb.append(ch); continue; }
            switch (ch) {
                case '{':
                case '[':
                    level++;
                    sb.append(ch).append('\n').append(indent(level));
                    break;
                case '}':
                case ']':
                    level = Math.max(level - 1, 0);
                    sb.append('\n').append(indent(level)).append(ch);
                    break;
                case ',':
                    sb.append(ch).append('\n').append(indent(level));
                    break;
                case ':':
                    sb.append(": ");
                    break;
                default:
                    if (!Character.isWhitespace(ch)) sb.append(ch);
            }
        }
        return sb.toString();
    }

    static final class CsvData {
        final List<String> comments = new ArrayList<>();
        List<String> header = new ArrayList<>();
        final List<String[]> rows = new ArrayList<>();
    }

    /** Lines starting with '#' are comments; the first other line is the header. */
    static CsvData parseCsv(String text) {
        CsvData d = new CsvData();
        boolean headerDone = false;
        for (String line : text.split("\r?\n")) {
            if (line.trim().isEmpty()) continue;
            if (line.startsWith("#")) { d.comments.add(line); continue; }
            List<String> cells = splitCsvLine(line);
            if (!headerDone) { d.header = cells; headerDone = true; }
            else d.rows.add(cells.toArray(new String[0]));
        }
        return d;
    }

    static List<String> splitCsvLine(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean q = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (q) {
                if (ch == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; }
                else if (ch == '"') q = false;
                else cur.append(ch);
            } else if (ch == '"') q = true;
            else if (ch == ',') { out.add(cur.toString()); cur.setLength(0); }
            else cur.append(ch);
        }
        out.add(cur.toString());
        return out;
    }
}
