package com.drehverschluss.statscope.core.enchant;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.jetbrains.annotations.Nullable;

/**
 * Enchantment part of the rule files (concept 14.1, phase 3.5). Merged like the other rules: maps by key, conditions
 * by id ({@code "disabled": true} removes one).
 *
 * <pre>
 * { "format": 1,
 *   "enchantment_effects": { "minecraft:damage": "damage", "minecraft:attributes": "attribute" },
 *   "enchantment_conditions": [
 *     { "id": "undead", "match": { "entity": "this", "type": "#minecraft:sensitive_to_smite" },
 *       "text": "statscope.enchantment.condition.undead" },
 *     { "id": "arrow", "match": { "entity": "direct_attacker", "type": "#minecraft:arrows" }, "always": true,
 *       "damage_kind": "arrow_base" } ],
 *   "enchantments": { "minecraft:looting": { "category": "code" } } }
 * </pre>
 *
 * @param effects    effect component → category; components of other mods that are not listed count as "code"
 * @param conditions known conditions, in file order
 * @param overrides  exceptions per enchantment id
 */
public record EnchantRules(Map<String, Category> effects, List<ConditionRule> conditions, Map<String, Override> overrides) {
    public static final EnchantRules EMPTY = new EnchantRules(Map.of(), List.of(), Map.of());

    /** Kind of an enchantment effect (concept 14.1). */
    public enum Category {
        /** Damage per hit ({@code minecraft:damage}). */
        DAMAGE,
        /** Attribute modifier ({@code minecraft:attributes}), already part of the item's attribute modifiers. */
        ATTRIBUTE,
        /** Protection points ({@code minecraft:damage_protection}). */
        PROTECTION,
        /** Other effect with a number from the data (Unbreaking, Knockback, Fire Aspect …). */
        OTHER,
        /** Known effect without a number (curses, sounds). */
        FLAG,
        /** Effect only in code: no number, name and description only. */
        CODE;

        public static final Codec<Category> CODEC = Codec.STRING.comapFlatMap(s -> {
            try {
                return DataResult.success(valueOf(s.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                return DataResult.error(() -> "Unknown enchantment category: " + s);
            }
        }, c -> c.name().toLowerCase(Locale.ROOT));
    }

    /**
     * What a known condition looks like.
     *
     * @param entity       {@code entity_properties}: which entity ("this", "attacker", "direct_attacker")
     * @param type         {@code entity_properties}: the predicate is exactly {@code {"type": <type>}}
     * @param damageTag    {@code damage_source_properties}: a tag the damage must have; "!tag" = must not have
     * @param damageDirect {@code damage_source_properties}: {@code "is_direct": true}
     */
    public record Match(Optional<String> entity, Optional<String> type, Optional<String> damageTag, Optional<Boolean> damageDirect) {
        public static final Codec<Match> CODEC = RecordCodecBuilder.<Match>create(i -> i.group(
            Codec.STRING.optionalFieldOf("entity").forGetter(Match::entity),
            Codec.STRING.optionalFieldOf("type").forGetter(Match::type),
            Codec.STRING.optionalFieldOf("damage_tag").forGetter(Match::damageTag),
            Codec.BOOL.optionalFieldOf("damage_direct").forGetter(Match::damageDirect)
        ).apply(i, Match::new)).validate(m -> m.damageTag.isEmpty() && m.damageDirect.isEmpty() && (m.entity.isEmpty() || m.type.isEmpty())
            ? DataResult.error(() -> "Condition match needs \"entity\" with \"type\", \"damage_tag\" or \"damage_direct\"") : DataResult.success(m));
    }

    /**
     * A known condition.
     *
     * @param text       translation key shown with the number ("+12.5 vs. undead"); unused for {@code always}
     * @param always     always met when the item is used normally (the number is counted like without a condition)
     * @param damageKind "arrow_base": damage goes onto the arrow's base damage (multiplied by its speed), not into the
     *                   attack damage of the item
     */
    public record ConditionRule(String id, Optional<Match> match, Optional<String> text, boolean always, Optional<String> damageKind, boolean disabled) {
        public static final Codec<ConditionRule> CODEC = RecordCodecBuilder.<ConditionRule>create(i -> i.group(
            Codec.STRING.fieldOf("id").forGetter(ConditionRule::id),
            Match.CODEC.optionalFieldOf("match").forGetter(ConditionRule::match),
            Codec.STRING.optionalFieldOf("text").forGetter(ConditionRule::text),
            Codec.BOOL.optionalFieldOf("always", false).forGetter(ConditionRule::always),
            Codec.STRING.optionalFieldOf("damage_kind").forGetter(ConditionRule::damageKind),
            Codec.BOOL.optionalFieldOf("disabled", false).forGetter(ConditionRule::disabled)
        ).apply(i, ConditionRule::new)).validate(r -> r.match.isEmpty() && !r.disabled
            ? DataResult.error(() -> "Condition " + r.id + " needs \"match\"") : DataResult.success(r));
    }

    /**
     * Exception for one enchantment.
     *
     * @param category forced category of all its effects (e.g. "code": no number)
     */
    public record Override(Optional<Category> category, boolean disabled) {
        public static final Codec<Override> CODEC = RecordCodecBuilder.create(i -> i.group(
            Category.CODEC.optionalFieldOf("category").forGetter(Override::category),
            Codec.BOOL.optionalFieldOf("disabled", false).forGetter(Override::disabled)
        ).apply(i, Override::new));
    }

    /** Category of an effect component; unlisted components of other mods are "code", unlisted vanilla ones "flag". */
    public Category category(String component) {
        String c = component.contains(":") ? component : "minecraft:" + component;
        Category cat = effects.get(c);
        if (cat != null) return cat;
        return c.startsWith("minecraft:") ? Category.FLAG : Category.CODE;
    }

    @Nullable
    public Category forcedCategory(String enchantment) {
        Override o = overrides.get(enchantment);
        return o == null ? null : o.category.orElse(null);
    }
}
