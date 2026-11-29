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
