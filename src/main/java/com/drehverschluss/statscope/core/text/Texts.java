package com.drehverschluss.statscope.core.text;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.jetbrains.annotations.Nullable;

/** Helpers that read or reshape component trees without changing what they say. */
public final class Texts {
    /** Apotheosis' value range component: {@code misc.apotheosis.affix_bounds(min, max)} ("[5 - 8]"). */
    public static final String AFFIX_BOUNDS_KEY = "misc.apotheosis.affix_bounds";
    private static final Pattern EFFECT_KEY = Pattern.compile("^effect\\.[a-z0-9_.-]+\\.[a-z0-9_/.-]+$");
    private static final String RANGE_DASH = "–";

    private Texts() {}

    /**
     * All value ranges of an affix text as "min–max" (en dash), in tree order. The bounds come from the arguments of
     * {@link #AFFIX_BOUNDS_KEY}, so the numbers are exactly the ones Apotheosis shows.
     */
    public static List<Component> ranges(Component text) {
        List<Component> out = new ArrayList<>(2);
        collectRanges(text, out, 0);
        return out;
    }

    private static void collectRanges(Component c, List<Component> out, int depth) {
        if (depth > 32) return;
        if (c.getContents() instanceof TranslatableContents tc) {
            Object[] args = tc.getArgs();
            if (tc.getKey().equals(AFFIX_BOUNDS_KEY) && args.length == 2) {
                out.add(Component.empty().append(arg(args[0])).append(RANGE_DASH).append(arg(args[1])));
                return;
            }
            for (Object a : args) {
                if (a instanceof Component ac) collectRanges(ac, out, depth + 1);
            }
        }
        for (Component s : c.getSiblings()) collectRanges(s, out, depth + 1);
    }

    private static Component arg(Object o) {
        Component c = o instanceof Component ac ? ac : Component.literal(String.valueOf(o));
        // the bounds are drawn in the color of the info line, not in their own
        return Component.literal(c.getString().strip());
    }

    /** First translation key of a mob effect ("effect.minecraft.speed") in the tree, or null. */
    @Nullable
    public static String effectKey(Component text) {
        return effectKey(text, 0);
    }

    @Nullable
    private static String effectKey(Component c, int depth) {
        if (depth > 32) return null;
        if (c.getContents() instanceof TranslatableContents tc) {
            if (EFFECT_KEY.matcher(tc.getKey()).matches()) return tc.getKey();
            for (Object a : tc.getArgs()) {
                if (a instanceof Component ac) {
                    String k = effectKey(ac, depth + 1);
                    if (k != null) return k;
                }
            }
        }
        for (Component s : c.getSiblings()) {
            String k = effectKey(s, depth + 1);
            if (k != null) return k;
        }
        return null;
    }

    /**
     * The same text with one color everywhere (keeps fonts, bold and the like). Icon glyphs keep their own color so
     * resource pack icons are not tinted.
     */
    public static MutableComponent recolor(FormattedText text, TextColor color) {
        MutableComponent out = Component.empty();
        text.visit((style, s) -> {
            if (s.isEmpty()) return Optional.empty();
            boolean icon = s.codePoints().allMatch(cp -> Glyphs.isIcon(cp) || cp == ' ');
            out.append(Component.literal(s).withStyle(icon ? style : style.withColor(color)));
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    /**
     * Splits off the first icon glyph of a line: returns the icon code point (or -1) and the text without it (styles
     * kept). "§f&lt;icon&gt;§r +3 Armor" → (icon, "+3 Armor").
     */
    public static IconSplit splitIcon(FormattedText text) {
        int icon = Glyphs.firstIcon(text.getString());
        if (icon < 0) return new IconSplit(-1, text instanceof Component c ? c : Component.literal(text.getString()));
        String g = Glyphs.toString(icon);
        MutableComponent out = Component.empty();
        boolean[] done = {false, false};
        text.visit((style, s) -> {
            String part = s;
            if (!done[0]) {
                int at = part.indexOf(g);
                if (at >= 0) {
                    part = part.substring(0, at) + part.substring(at + g.length());
                    done[0] = true;
                    done[1] = true; // drop one space right after the glyph
                }
            }
            if (done[1] && !part.isEmpty()) {
                if (part.charAt(0) == ' ') part = part.substring(1);
                if (!part.isEmpty()) done[1] = false;
            }
            if (!part.isEmpty()) out.append(Component.literal(part).withStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        return new IconSplit(icon, trimStart(out));
    }

    /** The string without its first icon glyph and the formatting codes around it, trimmed ("Attack Range"). */
    public static String stripIcon(String s) {
        int icon = Glyphs.firstIcon(s);
        return (icon >= 0 ? Glyphs.strip(s, icon) : s).strip();
    }

    /** Icon glyph and the rest of a line. */
    public record IconSplit(int icon, Component rest) {}

    /** Removes leading spaces of the first text node. */
    public static MutableComponent trimStart(Component c) {
        MutableComponent out = Component.empty();
        boolean[] start = {true};
        c.visit((style, s) -> {
            String part = s;
            if (start[0]) {
                part = part.stripLeading();
                if (!part.isEmpty()) start[0] = false;
            }
            if (!part.isEmpty()) out.append(Component.literal(part).withStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    /** "[Legendary]" → "Legendary" (only one pair of outer brackets, styles kept). */
    /** Space that the game's line splitter does not break at (it only breaks at U+0020). */
    public static final char KEEP_SPACE = ' ';

    /**
     * Spaces inside […] and (…) become {@link #KEEP_SPACE}, so wrapping never breaks inside a bracket group ("[⌛ 00:12]"
     * moves to the next line as a whole, phase 5). Text without brackets is returned as it is.
     */
    public static FormattedText keepGroups(FormattedText text) {
        String s = text.getString();
        if (s.indexOf('[') < 0 && s.indexOf('(') < 0) return text;
        MutableComponent out = Component.empty();
        int[] depth = {0};
        text.visit((style, part) -> {
            StringBuilder sb = new StringBuilder(part.length());
            for (int i = 0; i < part.length(); i++) {
                char ch = part.charAt(i);
                if (ch == '[' || ch == '(') depth[0]++;
                else if ((ch == ']' || ch == ')') && depth[0] > 0) depth[0]--;
                sb.append(ch == ' ' && depth[0] > 0 ? KEEP_SPACE : ch);
            }
            out.append(Component.literal(sb.toString()).withStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    /**
     * " ▲ 0.30" glued to the word before it: a comparison marker behind a value never wraps into a line of its own
     * (phase 6, HALT 1 a); the protected spaces become normal ones again after wrapping.
     */
    public static MutableComponent glued(Component marker) {
        MutableComponent out = Component.literal(String.valueOf(KEEP_SPACE));
        marker.visit((style, part) -> {
            out.append(Component.literal(part.replace(' ', KEEP_SPACE)).withStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    /** Back to normal spaces after wrapping (see {@link #keepGroups}). */
    public static FormattedText restoreSpaces(FormattedText text) {
        if (text.getString().indexOf(KEEP_SPACE) < 0) return text;
        MutableComponent out = Component.empty();
        text.visit((style, part) -> {
            out.append(Component.literal(part.replace(KEEP_SPACE, ' ')).withStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    public static MutableComponent stripBrackets(Component c) {
        String s = c.getString();
        String t = s.strip();
        if (!(t.startsWith("[") && t.endsWith("]"))) return c.copy();
        MutableComponent out = Component.empty();
        boolean[] first = {true};
        int last = s.lastIndexOf(']');
        int[] pos = {0};
        c.visit((style, part) -> {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < part.length(); i++) {
                int at = pos[0] + i;
                char ch = part.charAt(i);
                if (first[0] && ch == '[') {
                    first[0] = false;
                    continue;
                }
                if (at == last) continue;
                sb.append(ch);
            }
            pos[0] += part.length();
            if (!sb.isEmpty()) out.append(Component.literal(sb.toString()).withStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }
}
