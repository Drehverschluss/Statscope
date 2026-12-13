package com.drehverschluss.statscope.core.text;

/**
 * Icon glyphs of attribute icon resource packs. The packs put a private-use glyph into the translated attribute name
 * (e.g. "§f󜰃§r Attack Damage"); Statscope moves it to the front of its own lines (concept 4.2).
 * The code point ranges follow the facts published by Icon Leading Tooltip; the implementation is Statscope's own.
 */
public final class Glyphs {
    private static final int[][] RANGES = {
        {0xE000, 0xF8FF},
        {0xF900, 0xFAFF},
        {0x1CD00, 0x1CDFF},
        {0x1FB00, 0x1FBFF},
        {0xF0000, 0xFFFFD},
        {0x100000, 0x10FFFD}
    };

    private Glyphs() {}

    public static boolean isIcon(int cp) {
        for (int[] r : RANGES) {
            if (cp >= r[0] && cp <= r[1]) return true;
        }
        return false;
    }

    /** First icon code point in the text, or -1. Formatting codes (§x) are skipped. */
    public static int firstIcon(String s) {
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            if (cp == '§' && i + 1 < s.length()) {
                i += 2;
                continue;
            }
            if (isIcon(cp)) return cp;
            i += Character.charCount(cp);
        }
        return -1;
    }

    /** The icon code point if the text starts with one (only formatting codes and spaces before it), or -1. */
    public static int leadingIcon(String s) {
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            if (cp == '§' && i + 1 < s.length()) {
                i += 2;
                continue;
            }
            if (isIcon(cp)) return cp;
            if (!Character.isWhitespace(cp)) return -1;
            i += Character.charCount(cp);
        }
        return -1;
    }

    /**
     * Removes the first occurrence of the icon together with the formatting codes right around it and one space after
     * it. "§f&lt;icon&gt;§r Attack Damage" → "Attack Damage", "30.7 §f&lt;icon&gt;§r Attack Damage" → "30.7 Attack Damage".
     */
    public static String strip(String s, int icon) {
        String g = new String(Character.toChars(icon));
        int at = s.indexOf(g);
        if (at < 0) return s;
        int start = at, end = at + g.length();
        while (start >= 2 && s.charAt(start - 2) == '§') start -= 2;
        while (end + 1 < s.length() && s.charAt(end) == '§') end += 2;
        if (end < s.length() && s.charAt(end) == ' ') end++;
        else if (start > 0 && s.charAt(start - 1) == ' ') start--;
        return s.substring(0, start) + s.substring(end);
    }

    public static String toString(int cp) {
        return new String(Character.toChars(cp));
    }
}
