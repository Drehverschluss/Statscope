package com.drehverschluss.statscope.core.compare;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * Comparison rules of the rule files (phase 4, concept 6), section {@code "compare"}:
 * <pre>
 * "compare": {
 *   "partners": { "melee": { "slots": ["mainhand", "offhand"], "match": "category" },
 *                 "armor": { "slots": ["same_slot"], "match": "slot" },
 *                 "jewelry": { "slots": ["curios"], "match": "slot" } },
 *   "polarity": { "ranged_weapon:pull_time": "lower" }
 * }
 * </pre>
 * Partners merge by template, polarities by attribute id.
 *
 * @param partners where to look for the equipped item, per template
 * @param polarity "higher" (better when higher), "lower" or "neutral" per attribute id; attributes not listed use their
 *                 own sentiment (the color the game gives their values)
 */
public record CompareRules(Map<String, PartnerRule> partners, Map<String, Polarity> polarity) {
    public static final CompareRules EMPTY = new CompareRules(Map.of(), Map.of());

    /** Slot tokens of a partner rule. */
    public static final String MAINHAND = "mainhand", OFFHAND = "offhand", SAME_SLOT = "same_slot", CURIOS = "curios";

    /** How an equipped item must match the hovered one. */
    public enum Match {
        /** Same Apotheosis category (without Apotheosis: same template). */
        CATEGORY,
        /** Same Statscope template. */
        TEMPLATE,
        /** Same category and at least one shared digging action (pickaxe against pickaxe, not against an axe). */
        TOOL_KIND,
        /** Any equipment in that slot. */
        SLOT;

        public static final Codec<Match> CODEC = Codec.STRING.comapFlatMap(s -> {
            try {
                return DataResult.success(valueOf(s.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                return DataResult.error(() -> "Unknown match: " + s + " (category, template, tool_kind, slot)");
            }
        }, m -> m.name().toLowerCase(Locale.ROOT));
    }

    /** Whether a higher value is better. */
    public enum Polarity {
        HIGHER, LOWER, NEUTRAL;

        public static final Codec<Polarity> CODEC = Codec.STRING.comapFlatMap(s -> {
            try {
                return DataResult.success(valueOf(s.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                return DataResult.error(() -> "Unknown polarity: " + s + " (higher, lower, neutral)");
            }
        }, p -> p.name().toLowerCase(Locale.ROOT));
    }

    /**
     * @param slots slot tokens in the order they are checked: "mainhand", "offhand", "same_slot" (the armor slot of the
     *              item), "curios" (the curio slots the item fits), or an armor slot name ("head", "chest", "legs", "feet")
     */
    public record PartnerRule(List<String> slots, Match match) {
        public static final Codec<PartnerRule> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().fieldOf("slots").forGetter(PartnerRule::slots),
            Match.CODEC.optionalFieldOf("match", Match.CATEGORY).forGetter(PartnerRule::match)
        ).apply(i, PartnerRule::new));
    }

    @Nullable
    public PartnerRule partner(String template) {
        return partners.get(template);
    }

    /** Polarity override of the rule files, or null (the attribute's own sentiment counts). */
    @Nullable
    public Polarity polarityOf(String attributeId) {
        return polarity.get(attributeId);
    }
}
