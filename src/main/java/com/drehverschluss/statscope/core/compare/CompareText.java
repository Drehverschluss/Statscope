package com.drehverschluss.statscope.core.compare;

import com.drehverschluss.statscope.core.style.StyleDef;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/** Texts of the comparison shared by the views and the "also equipped" notes. */
public final class CompareText {
    private CompareText() {}

    /**
     * "3 better · 2 worse · 2 new · 3 lost", only the parts that are not zero; without any difference "No differences"
     * ({@code lower}: "no differences", for the "also equipped" note).
     */
    public static Component summary(CompareResult r, StyleDef.Compare c, Style dim, boolean lower) {
        MutableComponent s = Component.empty();
        boolean any = false;
        any = part(s, any, r.better(), "statscope.compare.sum.better", c.better(), dim);
        any = part(s, any, r.worse(), "statscope.compare.sum.worse", c.worse(), dim);
        any = part(s, any, r.added(), "statscope.compare.sum.new", c.added(), dim);
        any = part(s, any, r.removed(), "statscope.compare.sum.lost", c.lost(), dim);
        if (!any) s.append(Component.translatable(lower ? "statscope.compare.sum.none_short" : "statscope.compare.sum.none").withStyle(dim));
        return s;
    }

    /** "also equipped: Gold Ring · 1 new" (phase 5, part 0: the same summary as the compact mode). */
    public static Component also(Component name, CompareResult r, StyleDef.Compare c, Style dim) {
        return Component.translatable("statscope.compare.also", name, summary(r, c, dim, true)).withStyle(dim);
    }

    private static boolean part(MutableComponent s, boolean any, int n, String key, TextColor color, Style dim) {
        if (n <= 0) return any;
        if (any) s.append(Component.literal(" · ").withStyle(dim));
        s.append(Component.translatable(key, n).withStyle(Style.EMPTY.withColor(color)));
        return true;
    }

    /** "▲ 0.30" / "▼ 0.25" / "new" in the style's colors (the glyph gap can be switched off: "+0.30"). */
    public static Component mark(CompareResult.Mark mk, StyleDef.Compare c) {
        return switch (mk.change()) {
            case NEW -> Component.translatable("statscope.compare.new").withStyle(Style.EMPTY.withColor(c.added()));
            case BETTER, WORSE, CHANGED -> {
                TextColor col = mk.change() == CompareResult.Change.BETTER ? c.better() : mk.change() == CompareResult.Change.WORSE ? c.worse() : c.changed();
                // an arrow alone (a new gem, 0.1.1) has an empty amount
                String amount = mk.amount() == null ? "" : mk.amount();
                yield Component.literal((mk.up() ? c.up() : c.down()) + (c.glyphGap() && !amount.isEmpty() ? " " : "") + amount).withStyle(Style.EMPTY.withColor(col));
            }
        };
    }

    /** "equipped: Sharpness V (+3 Attack Damage)" under a marked line, with the info key. */
    public static Component equipped(Component what, Style dim) {
        return Component.translatable("statscope.compare.equipped_as", what).withStyle(dim);
    }
}
