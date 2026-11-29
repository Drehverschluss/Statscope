package com.drehverschluss.statscope.core.compare;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/**
 * Numbers as the tooltip shows them (phase 4): the comparison works on the shown value, so "+70%" against "+32%" is
 * 38 points, and the difference keeps the precision of the shown values ("24.77" against "24.47" → "0.30").
 */
public final class Numbers {
    private static final Pattern NUMBER = Pattern.compile("([-+−]?)(\\d+(?:\\.\\d+)?)(%?)");

    private Numbers() {}

    /**
     * A shown number.
     *
     * @param value    the number with its sign
     * @param decimals digits after the point as shown
     * @param unit     "%" if a percent sign follows, else ""
     */
    public record Shown(double value, int decimals, String unit) {}

    /** The first number in the text, or null. */
    @Nullable
    public static Shown first(@Nullable String text) {
        if (text == null) return null;
        Matcher m = NUMBER.matcher(text);
        return m.find() ? shown(m) : null;
    }

    /** All numbers in the text, in order. */
    public static List<Shown> all(@Nullable String text) {
        List<Shown> out = new ArrayList<>();
        if (text == null) return out;
        Matcher m = NUMBER.matcher(text);
        while (m.find()) out.add(shown(m));
        return out;
    }

    /** The text with every number replaced by "#" (two texts with the same template say the same with other numbers). */
    public static String template(String text) {
        return NUMBER.matcher(text).replaceAll("#");
    }

    private static Shown shown(Matcher m) {
        String digits = m.group(2);
        int dot = digits.indexOf('.');
        double v = Double.parseDouble(digits);
        if (!m.group(1).isEmpty() && m.group(1).charAt(0) != '+') v = -v;
        return new Shown(v, dot < 0 ? 0 : digits.length() - dot - 1, m.group(3));
    }

    /**
     * Difference {@code a − b} rounded to the precision of the shown values (the larger of both).
     *
     * @return the absolute difference as text ("0.30", "38"), or null if both show the same number
     */
    @Nullable
    public static String difference(Shown a, Shown b) {
        int decimals = Math.max(a.decimals(), b.decimals());
        boolean percent = "%".equals(a.unit()) || "%".equals(b.unit());
        // percent values Statscope writes itself: at most one decimal, whole numbers without one (phase 5, part 0)
        if (percent) decimals = Math.min(decimals, 1);
        BigDecimal d = BigDecimal.valueOf(a.value()).subtract(BigDecimal.valueOf(b.value())).abs().setScale(decimals, RoundingMode.HALF_UP);
        if (d.signum() == 0) return null;
        if (percent) d = d.stripTrailingZeros();
        return d.toPlainString();
    }

    /** A percent number as Statscope writes it: at most one decimal, whole numbers without ("66.7", "50"). */
    public static String percent(double v) {
        BigDecimal d = BigDecimal.valueOf(v).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros();
        if (d.scale() < 0) d = d.setScale(0, RoundingMode.UNNECESSARY);
        if (d.signum() == 0) return "0";
        return d.toPlainString();
    }

    /** "+66.7" / "-5" (sign always written). */
    public static String signedPercent(double v) {
        return (v >= 0 ? "+" : "-") + percent(Math.abs(v));
    }

    /** Difference of two counts ("2"), or null if equal. */
    @Nullable
    public static String difference(double a, double b) {
        return difference(new Shown(a, 0, ""), new Shown(b, 0, ""));
    }
}
