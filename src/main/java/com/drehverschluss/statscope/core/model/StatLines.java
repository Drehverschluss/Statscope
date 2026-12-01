package com.drehverschluss.statscope.core.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Order of the stat affix lines and the attribute descriptions (phase 6).
 * <p>
 * Apotheosis adds its affix modifiers in the order of its affix map, which changes from game start to game start.
 * Statscope sorts them itself: first the affixes on the attributes of the core stats, in the order of the core stats,
 * then the others by attribute id; ties by operation, then affix id, then the original order.
 */
public final class StatLines {
    private StatLines() {}

    /**
     * The lines of one stat affix modifier (the affix line and its info lines).
     *
     * @param attribute attribute id ("minecraft:generic.attack_damage"; the attack range as "statscope:attack_range")
     * @param operation ordinal of the modifier operation
     * @param affix     affix id ("apotheosis:sword/attribute/violent")
     * @param nameKey   translation key of the shown name (for the description)
     */
    public record AffixGroup(String attribute, int operation, String affix, String nameKey, List<TooltipLine> lines) {}

    /**
     * One line of the affix group (0.1.1, concept 15.2).
     *
     * @param lead    the modifier that names the line (the affix, or the first gem of a gem line)
     * @param parts   the modifiers whose sum the line shows
     * @param gemOnly a line of gems alone ("◇")
     */
    public record GroupLine(AttributePart lead, List<AttributePart> parts, boolean gemOnly) {
        public double amount() {
            double s = 0;
            for (AttributePart p : parts) s += p.amount();
            return s;
        }
    }

    /**
     * The affix group lines of one attribute line (all parts share attribute, slot group and, outside base attributes,
     * the operation). One line per affix modifier ("◆ +9.5 Attack Damage"). With {@code withGems} (the attribute has no base
     * line, concept 15.2) the gems join the first affix line ("◆ +55.75% Crit Chance" = affix + gem), or, without an affix,
     * get one line of their own ("◇ +0.98% Spell Vampire"). Base, power level and enchantment parts never show here.
     */
    public static List<GroupLine> affixGroup(List<AttributePart> parts, boolean withGems) {
        List<AttributePart> affixes = new ArrayList<>(), gems = new ArrayList<>();
        for (AttributePart p : parts) {
            if (p.kind() == AttributePart.Kind.AFFIX) affixes.add(p);
            else if (withGems && p.kind() == AttributePart.Kind.GEM) gems.add(p);
        }
        List<GroupLine> out = new ArrayList<>();
        if (affixes.isEmpty()) {
            if (!gems.isEmpty()) out.add(new GroupLine(gems.get(0), List.copyOf(gems), true));
            return out;
        }
        for (int i = 0; i < affixes.size(); i++) {
            List<AttributePart> in = new ArrayList<>();
            in.add(affixes.get(i));
            if (i == 0) in.addAll(gems);
            out.add(new GroupLine(affixes.get(i), List.copyOf(in), false));
        }
        return out;
    }

    /** The groups in the fixed order; {@code coreOrder} = attribute ids of the shown core stats. */
    public static List<AffixGroup> sortAffixes(List<AffixGroup> groups, List<String> coreOrder) {
        List<AffixGroup> sorted = new ArrayList<>(groups);
        sorted.sort(Comparator.<AffixGroup>comparingInt(g -> rank(g.attribute(), coreOrder))
            .thenComparing(AffixGroup::attribute)
            .thenComparingInt(AffixGroup::operation)
            .thenComparing(AffixGroup::affix)); // List.sort is stable: equal keys keep their original order
        return sorted;
    }

    private static int rank(String attribute, List<String> coreOrder) {
        int i = coreOrder.indexOf(attribute);
        return i >= 0 ? i : coreOrder.size();
    }

    /**
     * Attribute descriptions (phase 6): each description once per tooltip, at the first line of its attribute; only if
     * the style wants them and the key {@code <description id>.desc} is translated.
     */
    public static final class Descriptions {
        private final boolean enabled;
        private final Predicate<String> translated;
        private final Set<String> done = new HashSet<>();

        public Descriptions(boolean enabled, Predicate<String> translated) {
            this.enabled = enabled;
            this.translated = translated;
        }

        /** The description key to show for this name key now ("attribute.name.generic.armor.desc"), or null. */
        public String take(String nameKey) {
            if (!enabled || nameKey == null || nameKey.isEmpty()) return null;
            String key = nameKey + ".desc";
            if (!done.add(key)) return null;
            return translated.test(key) ? key : null;
        }
    }
}
