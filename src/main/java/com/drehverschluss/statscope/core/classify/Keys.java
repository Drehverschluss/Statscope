package com.drehverschluss.statscope.core.classify;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.jetbrains.annotations.Nullable;

/** Reads translation keys and styles out of a component tree (contents, translation arguments, siblings). */
public final class Keys {
    private Keys() {}

    /** Key of the outermost component, or null if it is not translatable. */
    @Nullable
    public static String outerKey(FormattedText t) {
        return t instanceof Component c && c.getContents() instanceof TranslatableContents tc ? tc.getKey() : null;
    }

    /** All translation keys in the tree, depth first (outer key first). */
    public static List<String> allKeys(FormattedText t) {
        List<String> out = new ArrayList<>(4);
        if (t instanceof Component c) collect(c, out, 0);
        return out;
    }

    private static void collect(Component c, List<String> out, int depth) {
        if (depth > 32) return;
        if (c.getContents() instanceof TranslatableContents tc) {
            out.add(tc.getKey());
            for (Object a : tc.getArgs()) {
                if (a instanceof Component ac) collect(ac, out, depth + 1);
            }
        }
        for (Component s : c.getSiblings()) collect(s, out, depth + 1);
    }

    /** True if the style of any node of the tree passes the test. */
    public static boolean anyStyle(FormattedText t, Predicate<Style> test) {
        return t instanceof Component c && anyStyle(c, test, 0);
    }

    private static boolean anyStyle(Component c, Predicate<Style> test, int depth) {
        if (depth > 32) return false;
        if (test.test(c.getStyle())) return true;
        if (c.getContents() instanceof TranslatableContents tc) {
            for (Object a : tc.getArgs()) {
                if (a instanceof Component ac && anyStyle(ac, test, depth + 1)) return true;
            }
        }
        for (Component s : c.getSiblings()) {
            if (anyStyle(s, test, depth + 1)) return true;
        }
        return false;
    }

    /** True if the line has no translation key anywhere (only literal text). */
    public static boolean isLiteralOnly(FormattedText t) {
        if (!(t instanceof Component c)) return true;
        return allKeys(c).isEmpty() && (c.getContents() instanceof PlainTextContents || c.getContents() == PlainTextContents.EMPTY);
    }
}
