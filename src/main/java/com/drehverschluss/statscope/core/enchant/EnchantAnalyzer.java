package com.drehverschluss.statscope.core.enchant;

import com.drehverschluss.statscope.core.enchant.EnchantRules.Category;
import com.drehverschluss.statscope.core.enchant.EnchantRules.ConditionRule;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the effects of an enchantment (the {@code "effects"} object of its definition, as JSON) into a flat list of
 * effects with their category and condition (concept 14.1). Works for vanilla components, overrides of packs and
 * enchantments of other mods alike; nothing about single enchantments is built in.
 * <p>
 * Conditions are sorted into four levels: none (C0), only the item itself ({@code match_tool}, C1), always met in normal
 * use or a chance from the data (C2), at the target or the surroundings (C3). Only C0–C2 are counted into values; C3
 * keeps the number at the enchantment with a condition text.
 */
public final class EnchantAnalyzer {
    private EnchantAnalyzer() {}

    /** Condition of an effect. */
    public record Cond(int level, List<ItemCheck> itemChecks, List<String> texts, boolean unknown, @Nullable JsonElement chance,
                       @Nullable String damageKind) {
        public static final Cond NONE = new Cond(0, List.of(), List.of(), false, null, null);

        /** The number counts like without a condition (C0–C2). */
        public boolean countable() {
            return level <= 2;
        }
    }

    /** {@code match_tool}: the item must (or with {@code inverted} must not) match {@code items}. */
    public record ItemCheck(JsonElement items, boolean inverted) {}

    /**
     * One effect.
     *
     * @param component  effect component ("minecraft:damage")
     * @param type       effect type without the default namespace ("add", "multiply", "remove_binomial", "ignite",
     *                   "damage_entity", "attribute" …); for {@code minecraft:attributes} "attribute"
     * @param value      main level based value (add/set value, multiply factor, chance, duration, attribute amount)
     * @param value2     second value (max damage of damage_entity), or null
     * @param attribute  attribute id for attribute effects
     * @param operation  attribute operation
     * @param modifierId id of the attribute modifier (the game adds "/&lt;slot&gt;")
     * @param affected   post_attack: who is affected ("victim", "attacker")
     */
    public record Effect(String component, Category category, String type, @Nullable JsonElement value, @Nullable JsonElement value2,
                         @Nullable String attribute, @Nullable String operation, @Nullable String modifierId, Cond cond,
                         @Nullable String affected) {}

    public static List<Effect> analyze(String enchantmentId, @Nullable JsonObject effects, EnchantRules rules) {
        List<Effect> out = new ArrayList<>();
        if (effects == null) return out;
        Category forced = rules.forcedCategory(enchantmentId);
        for (Map.Entry<String, JsonElement> en : effects.entrySet()) {
            String comp = en.getKey().contains(":") ? en.getKey() : "minecraft:" + en.getKey();
            Category cat = forced != null ? forced : rules.category(comp);
            JsonElement v = en.getValue();
            if (cat == Category.CODE || !comp.startsWith("minecraft:")) {
                out.add(new Effect(comp, Category.CODE, "", null, null, null, null, null, Cond.NONE, null));
                continue;
            }
            if (comp.equals("minecraft:attributes")) {
                for (JsonElement a : list(v)) {
                    if (!a.isJsonObject()) continue;
                    JsonObject o = a.getAsJsonObject();
                    out.add(new Effect(comp, cat, "attribute", o.get("amount"), null, str(o, "attribute"), str(o, "operation"), str(o, "id"),
                        Cond.NONE, null));
                }
                continue;
            }
            // a single value effect without condition (crossbow_charge_time, trident_spin_attack_strength)
            if (v.isJsonObject() && v.getAsJsonObject().has("type") && !v.getAsJsonObject().has("effect")) {
                addEffect(out, comp, cat, v.getAsJsonObject(), Cond.NONE, null);
                continue;
            }
            for (JsonElement ce : list(v)) {
                if (!ce.isJsonObject()) continue;
                JsonObject o = ce.getAsJsonObject();
                Cond cond = classify(o.get("requirements"), rules);
                JsonElement eff = o.get("effect");
                if (eff == null || !eff.isJsonObject()) {
                    out.add(new Effect(comp, cat, "", null, null, null, null, null, cond, str(o, "affected")));
                    continue;
                }
                addEffect(out, comp, cat, eff.getAsJsonObject(), cond, str(o, "affected"));
            }
        }
        return out;
    }

    private static void addEffect(List<Effect> out, String comp, Category cat, JsonObject eff, Cond cond, @Nullable String affected) {
        String type = LevelValues.type(eff);
        String rawType = str(eff, "type");
        if (rawType != null && rawType.contains(":") && !rawType.startsWith("minecraft:")) {
            out.add(new Effect(comp, Category.CODE, rawType, null, null, null, null, null, cond, affected));
            return;
        }
        switch (type) {
            case "all_of" -> {
                for (JsonElement e : list(eff.get("effects"))) {
                    if (e.isJsonObject()) addEffect(out, comp, cat, e.getAsJsonObject(), cond, affected);
                }
            }
            case "add", "set" -> out.add(new Effect(comp, cat, type, eff.get("value"), null, null, null, null, cond, affected));
            case "multiply" -> out.add(new Effect(comp, cat, type, eff.get("factor"), null, null, null, null, cond, affected));
            case "remove_binomial" -> out.add(new Effect(comp, cat, type, eff.get("chance"), null, null, null, null, cond, affected));
            case "ignite" -> out.add(new Effect(comp, cat, type, eff.get("duration"), null, null, null, null, cond, affected));
            case "damage_entity" -> out.add(new Effect(comp, cat, type, eff.get("min_damage"), eff.get("max_damage"), null, null, null, cond, affected));
            case "damage_item" -> out.add(new Effect(comp, cat, type, eff.get("amount"), null, null, null, null, cond, affected));
            case "attribute" -> out.add(new Effect(comp, cat, type, eff.get("amount"), null, str(eff, "attribute"), str(eff, "operation"),
                str(eff, "id"), cond, affected));
            default -> out.add(new Effect(comp, Category.FLAG, type, null, null, null, null, null, cond, affected));
        }
    }

    // ------------------------------------------------------------------------------------------------ conditions

    private static final class CondBuilder {
        int level;
        final List<ItemCheck> items = new ArrayList<>();
        final List<String> texts = new ArrayList<>();
        boolean unknown;
        JsonElement chance;
        String damageKind;

        void level(int l) {
            level = Math.max(level, l);
        }

        Cond build() {
            return new Cond(level, List.copyOf(items), List.copyOf(texts), unknown, chance, damageKind);
        }
    }

    public static Cond classify(@Nullable JsonElement c, EnchantRules rules) {
        if (c == null || c.isJsonNull()) return Cond.NONE;
        CondBuilder b = new CondBuilder();
        classify(c, rules, b, false);
        return b.build();
    }

    private static void classify(JsonElement c, EnchantRules rules, CondBuilder b, boolean inverted) {
        if (c.isJsonArray()) {
            for (JsonElement e : c.getAsJsonArray()) classify(e, rules, b, inverted);
            return;
        }
        if (!c.isJsonObject()) {
            unknown(b);
            return;
        }
        JsonObject o = c.getAsJsonObject();
        String t = str(o, "condition");
        t = t == null ? "" : t.startsWith("minecraft:") ? t.substring("minecraft:".length()) : t;
        switch (t) {
            case "match_tool" -> {
                JsonObject pred = o.has("predicate") && o.get("predicate").isJsonObject() ? o.getAsJsonObject("predicate") : new JsonObject();
                if (pred.size() == 1 && pred.has("items")) {
                    b.items.add(new ItemCheck(pred.get("items"), inverted));
                    b.level(1);
                } else {
                    unknown(b);
                }
            }
            case "inverted" -> {
                JsonElement term = o.get("term");
                if (term != null && term.isJsonObject() && "match_tool".equals(strip(str(term.getAsJsonObject(), "condition")))) {
                    classify(term, rules, b, !inverted);
                } else {
                    unknown(b);
                }
            }
            case "all_of" -> {
                if (inverted) {
                    unknown(b);
                } else {
                    for (JsonElement e : list(o.get("terms"))) classify(e, rules, b, false);
                }
            }
            case "random_chance" -> {
                JsonElement ch = o.get("chance");
                if (ch != null && ch.isJsonObject() && "enchantment_level".equals(LevelValues.type(ch.getAsJsonObject()))) ch = ch.getAsJsonObject().get("amount");
                chance(b, ch);
            }
            case "random_chance_with_enchanted_bonus" -> chance(b, o.get("enchanted_chance"));
            case "damage_source_properties" -> damageSource(o, rules, b);
            case "entity_properties" -> {
                String entity = str(o, "entity");
                JsonObject pred = o.has("predicate") && o.get("predicate").isJsonObject() ? o.getAsJsonObject("predicate") : new JsonObject();
                String type = pred.size() == 1 && pred.has("type") && pred.get("type").isJsonPrimitive() ? pred.get("type").getAsString() : null;
                ConditionRule hit = null;
                if (type != null) {
                    for (ConditionRule r : rules.conditions()) {
                        if (r.match().isPresent() && r.match().get().entity().map(e -> e.equals(entity == null ? "this" : entity)).orElse(false)
                            && r.match().get().type().map(type::equals).orElse(false)) {
                            hit = r;
                            break;
                        }
                    }
                }
                apply(hit, b);
            }
            case "killed_by_player" -> b.level(2);
            default -> unknown(b);
        }
    }

    private static void damageSource(JsonObject o, EnchantRules rules, CondBuilder b) {
        JsonObject pred = o.has("predicate") && o.get("predicate").isJsonObject() ? o.getAsJsonObject("predicate") : new JsonObject();
        for (Map.Entry<String, JsonElement> en : pred.entrySet()) {
            switch (en.getKey()) {
                case "tags" -> {
                    for (JsonElement tag : list(en.getValue())) {
                        if (!tag.isJsonObject()) {
                            unknown(b);
                            continue;
                        }
                        String id = str(tag.getAsJsonObject(), "id");
                        boolean expected = !tag.getAsJsonObject().has("expected") || tag.getAsJsonObject().get("expected").getAsBoolean();
                        String key = (expected ? "" : "!") + id;
                        ConditionRule hit = null;
                        for (ConditionRule r : rules.conditions()) {
                            if (r.match().isPresent() && r.match().get().damageTag().map(key::equals).orElse(false)) {
                                hit = r;
                                break;
                            }
                        }
                        apply(hit, b);
                    }
                }
                case "is_direct" -> {
                    ConditionRule hit = null;
                    boolean v = en.getValue().getAsBoolean();
                    for (ConditionRule r : rules.conditions()) {
                        if (r.match().isPresent() && r.match().get().damageDirect().map(d -> d == v).orElse(false)) {
                            hit = r;
                            break;
                        }
                    }
                    apply(hit, b);
                }
                default -> unknown(b);
            }
        }
    }

    private static void apply(@Nullable ConditionRule r, CondBuilder b) {
        if (r == null) {
            unknown(b);
            return;
        }
        if (r.always()) {
            b.level(2);
            r.damageKind().ifPresent(k -> b.damageKind = k);
        } else {
            b.level(3);
            if (r.text().isPresent()) b.texts.add(r.text().get());
            else b.unknown = true;
        }
    }

    private static void chance(CondBuilder b, @Nullable JsonElement ch) {
        b.level(2);
        b.chance = ch;
    }

    private static void unknown(CondBuilder b) {
        b.level(3);
        b.unknown = true;
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static List<JsonElement> list(@Nullable JsonElement e) {
        List<JsonElement> l = new ArrayList<>();
        if (e == null) return l;
        if (e.isJsonArray()) {
            for (JsonElement x : (JsonArray) e) l.add(x);
        } else {
            l.add(e);
        }
        return l;
    }

    @Nullable
    private static String str(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : null;
    }

    @Nullable
    private static String strip(@Nullable String s) {
        return s == null ? null : s.startsWith("minecraft:") ? s.substring("minecraft:".length()) : s;
    }
}
