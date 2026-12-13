package com.drehverschluss.statscope.core.view;

import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.text.Glyphs;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.Nullable;

/**
 * Equal spell schools of the base values and the affix group in one line (0.1.3, concept 16.2), like the core stats of
 * caster weapons since 0.1.1 (concept 15.10):
 * <pre>
 * ◇ +9.74% Spell Power
 *     Air · Arcane · Earth · Fire · Frost · Lightning · Soul · Water
 * ◇ +9.74% Healing Power
 * </pre>
 * Schools fold together when their lines are equal in everything: the shown (rounded) number, the operation, the kind of
 * line (base value, affix "◆", gem "◇"), the colors and the star. Healing Power has no shared name and never folds; a
 * school alone stays a normal line. The group stands where its first school stands; the second line lists the schools in
 * the order of the school list (as in the small core stat line). The views fold only without the info key and without a
 * comparison; the lines of the model and their idents stay as they are.
 */
public final class SchoolFold {
    /** The lines that can fold: base values, affix lines and gem lines. */
    public static final Set<String> RULES = Set.of("data:base", "data:affix_stat", "data:gem_stat");

    private SchoolFold() {}

    /**
     * Groups of one section.
     *
     * @param groups first line of each group (in the section's order) → all lines of the group in school order
     * @param folded the other lines of the groups (not shown on their own)
     */
    public record Plan(Map<TooltipLine, List<TooltipLine>> groups, Set<TooltipLine> folded) {
        public static final Plan NONE = new Plan(Map.of(), Set.of());

        /** The group that stands at this line, or null. */
        @Nullable
        public List<TooltipLine> groupAt(TooltipLine l) {
            return groups.get(l);
        }

        /** The line is part of a group that stands elsewhere. */
        public boolean skip(TooltipLine l) {
            return folded.contains(l);
        }

        public boolean isEmpty() {
            return groups.isEmpty();
        }
    }

    /** Groups of the lines of one section (in their shown order); {@code allowed} can keep lines out. */
    public static Plan plan(List<TooltipLine> lines, Predicate<TooltipLine> allowed) {
        Map<String, List<TooltipLine>> byKey = new LinkedHashMap<>();
        for (TooltipLine l : lines) {
            String k = key(l);
            if (k == null || !allowed.test(l)) continue;
            List<TooltipLine> g = byKey.computeIfAbsent(k, x -> new ArrayList<>());
            // the same school twice (two slot groups) never folds with itself
            int order = fold(l).order();
            if (g.stream().noneMatch(o -> fold(o).order() == order)) g.add(l);
        }
        Map<TooltipLine, List<TooltipLine>> groups = new IdentityHashMap<>();
        Set<TooltipLine> folded = Collections.newSetFromMap(new IdentityHashMap<>());
        for (List<TooltipLine> g : byKey.values()) {
            if (g.size() < 2) continue;
            List<TooltipLine> sorted = new ArrayList<>(g);
            sorted.sort(Comparator.comparingInt(l -> fold(l).order())); // stable
            groups.put(g.get(0), List.copyOf(sorted));
            for (int i = 1; i < g.size(); i++) folded.add(g.get(i));
        }
        return groups.isEmpty() ? Plan.NONE : new Plan(groups, folded);
    }

    /** What two lines must share to fold together, or null if the line cannot fold. */
    @Nullable
    static String key(TooltipLine l) {
        if (!l.isText() || l.visibility() != Visibility.ALWAYS || !RULES.contains(l.ruleId())) return null;
        if (!(l.payload() instanceof Payload.Stat s) || s.school() == null || s.group() == null || s.fold() == null) return null;
        return l.section() + "\n" + l.ruleId() + "\n" + s.value().getString() + "\n" + s.fold().operation() + "\n"
            + Objects.toString(s.text().getStyle().getColor()) + "\n" + Objects.toString(s.value().getStyle().getColor()) + "\n" + s.star();
    }

    private static Payload.Fold fold(TooltipLine l) {
        return ((Payload.Stat) l.payload()).fold();
    }

    /** The first line of a group: "+9.74% Spell Power" in the color of the lines. */
    public static MutableComponent head(List<TooltipLine> group) {
        Payload.Stat s = (Payload.Stat) group.get(0).payload();
        return Component.literal(s.value().getString() + " " + s.group().getString()).withStyle(s.text().getStyle());
    }

    /** Icon glyph of the shared name, or -1. */
    public static int headIcon(List<TooltipLine> group) {
        return ((Payload.Stat) group.get(0).payload()).fold().groupIcon();
    }

    public static boolean star(List<TooltipLine> group) {
        return ((Payload.Stat) group.get(0).payload()).star();
    }

    /** The second line: "⚛Arcane · 🔥Fire · ❄Frost" (icon glyph and the school's own name, separators in {@code sep}). */
    public static MutableComponent schools(List<TooltipLine> group, Style sep) {
        MutableComponent c = Component.empty();
        for (int i = 0; i < group.size(); i++) {
            Payload.Stat s = (Payload.Stat) group.get(i).payload();
            if (i > 0) c.append(Component.literal(" · ").withStyle(sep));
            if (s.icon() >= 0) c.append(Component.literal(Glyphs.toString(s.icon())).withStyle(ChatFormatting.WHITE));
            c.append(s.school());
        }
        return c;
    }
}
