package app.updroid;

import java.util.List;
import java.util.Locale;

/**
 * How UpDroid compares the labels and texts it reads on screen. Plain Java
 * with no Android classes, so it's covered by unit tests (TextTest).
 */
final class Text {
    private Text() {
    }

    /** Lower case, plain spaces, straight apostrophes, no trailing dots or ellipses. */
    static String clean(String s) {
        return s.replace('\u00A0', ' ').replace('\u2019', '\'').replaceAll("\\s+", " ")
                .trim().replaceAll("[.\u2026]+$", "").trim().toLowerCase(Locale.ROOT);
    }

    /** True if {@code text} starts with one of {@code wanted}, compared clean. */
    static boolean startsWithAny(String text, List<String> wanted) {
        String t = clean(text);
        for (String w : wanted) if (t.startsWith(clean(w))) return true;
        return false;
    }

    /** True if {@code text} is exactly one of {@code labels}, compared clean ("Updated" isn't "Update"). */
    static boolean isExactly(String text, List<String> labels) {
        String t = clean(text);
        for (String l : labels) if (t.equals(clean(l))) return true;
        return false;
    }

    /** A label matches: equal, or for a partial step, containing it. */
    static boolean matches(String value, String label, boolean partial) {
        if (value == null) return false;
        String v = clean(value);
        String l = clean(label);
        return partial ? v.contains(l) : v.equals(l);
    }

    /** What follows a heading phrase at the start of {@code t}, or null if it doesn't start with one. */
    static String afterHeading(String t, List<String> headings) {
        String ct = clean(t);
        for (String h : headings) {
            String ch = clean(h);
            if (!ct.startsWith(ch)) continue;
            int i = t.toLowerCase(Locale.ROOT).indexOf(h.toLowerCase(Locale.ROOT));
            return i >= 0 ? t.substring(i + h.length()) : "";
        }
        return null;
    }

    /** Adds each line or comma/colon-separated part of {@code text} to {@code out}, once. */
    static void addParts(List<String> out, String text) {
        for (String part : text.split("[\\n,:;\u2022\u00B7]+")) {
            String p = part.trim();
            if (!p.isEmpty() && !out.contains(p)) out.add(p);
        }
    }
}
