package com.drehverschluss.statscope.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.drehverschluss.statscope.core.enchant.AttackRange;
import com.drehverschluss.statscope.core.enchant.EnchantAnalyzer;
import com.drehverschluss.statscope.core.enchant.EnchantAnalyzer.Effect;
import com.drehverschluss.statscope.core.enchant.EnchantRules;
import com.drehverschluss.statscope.core.enchant.LevelValues;
import com.drehverschluss.statscope.core.enchant.Totals;
import com.drehverschluss.statscope.core.rules.RuleSet;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.item.enchantment.LevelBasedValue;
import org.junit.jupiter.api.Test;

/** Phase 3.5: level based values, conditions in four levels, attack range, totals with enchantments, rule files. */
class EnchantTest {
    private static final RuleSet RULES = TestData.shippedRules(new ArrayList<>());

    private static JsonElement j(String s) {
        return JsonParser.parseString(s);
    }

    // ------------------------------------------------------------------------------------------------ level based values

    @Test
    void levelBasedValuesLikeVanilla() {
        String[] values = {
            "2.5",
            "4",
            "{\"type\":\"minecraft:linear\",\"base\":1.0,\"per_level_above_first\":0.5}",
            "{\"type\":\"minecraft:clamped\",\"value\":{\"type\":\"minecraft:linear\",\"base\":20,\"per_level_above_first\":-2},\"min\":1,\"max\":15}",
            "{\"type\":\"minecraft:fraction\",\"numerator\":{\"type\":\"minecraft:linear\",\"base\":1,\"per_level_above_first\":1},"
                + "\"denominator\":{\"type\":\"minecraft:linear\",\"base\":2,\"per_level_above_first\":1}}",
            "{\"type\":\"minecraft:levels_squared\",\"added\":1.0}",
            "{\"type\":\"minecraft:lookup\",\"values\":[0.1,0.2,0.3,0.4],\"fallback\":0.5}"
        };
        float[][] expected = {
            {2.5F, 2.5F, 2.5F, 2.5F, 2.5F, 2.5F},
            {4F, 4F, 4F, 4F, 4F, 4F},
            {1F, 1.5F, 2F, 2.5F, 3F, 3.5F},
            {15F, 15F, 15F, 14F, 12F, 10F},
            {0.5F, 2F / 3F, 0.75F, 0.8F, 5F / 6F, 6F / 7F},
            {2F, 5F, 10F, 17F, 26F, 37F},
            {0.1F, 0.2F, 0.3F, 0.4F, 0.5F, 0.5F}
        };
        for (int i = 0; i < values.length; i++) {
            JsonElement v = j(values[i]);
            LevelBasedValue vanilla = LevelBasedValue.CODEC.parse(JsonOps.INSTANCE, v).getOrThrow();
            for (int level = 1; level <= 6; level++) {
                Float mine = LevelValues.eval(v, level);
                assertEquals(expected[i][level - 1], mine, 1e-6F, values[i] + " @" + level);
                assertEquals(vanilla.calculate(level), mine, 0F, "same as vanilla: " + values[i] + " @" + level);
            }
        }
        assertNull(LevelValues.eval(j("{\"type\":\"othermod:curve\",\"x\":1}"), 1), "unknown type: no number");
        assertNull(LevelValues.eval(j("{\"type\":\"minecraft:constant\",\"value\":4}"), 1), "no such type in vanilla");
        assertNull(LevelValues.eval(j("{\"type\":\"minecraft:linear\",\"base\":1}"), 1), "malformed: no number");
    }

    // ------------------------------------------------------------------------------------------------ conditions

    private static List<Effect> analyze(String id, String effects) {
        return EnchantAnalyzer.analyze(id, j(effects).getAsJsonObject(), RULES.enchantments());
    }

    @Test
    void conditionLevels() {
        // C0: Sharpness
        Effect sharp = analyze("minecraft:sharpness", """
            {"minecraft:damage":[{"effect":{"type":"minecraft:add","value":{"type":"minecraft:linear","base":1.0,"per_level_above_first":0.5}}}]}
            """).get(0);
        assertEquals(EnchantRules.Category.DAMAGE, sharp.category());
        assertEquals(0, sharp.cond().level());
        assertEquals(3F, LevelValues.eval(sharp.value(), 5));

        // C1: Unbreaking (match_tool on the item, once inverted)
        List<Effect> unb = analyze("minecraft:unbreaking", """
            {"minecraft:item_damage":[
              {"effect":{"type":"minecraft:remove_binomial","chance":0.3},
               "requirements":{"condition":"minecraft:match_tool","predicate":{"items":"#minecraft:enchantable/armor"}}},
              {"effect":{"type":"minecraft:remove_binomial","chance":0.75},
               "requirements":{"condition":"minecraft:inverted","term":{"condition":"minecraft:match_tool","predicate":{"items":"#minecraft:enchantable/armor"}}}}]}
            """);
        assertEquals(1, unb.get(0).cond().level());
        assertFalse(unb.get(0).cond().itemChecks().get(0).inverted());
        assertTrue(unb.get(1).cond().itemChecks().get(0).inverted());
        assertTrue(unb.get(1).cond().countable());

        // C2: Power without the Ranged Weapon API (arrow as direct attacker, arrow base damage)
        Effect power = analyze("minecraft:power", """
            {"minecraft:damage":[{"effect":{"type":"minecraft:add","value":{"type":"minecraft:linear","base":0.5,"per_level_above_first":0.5}},
             "requirements":{"condition":"minecraft:entity_properties","entity":"direct_attacker","predicate":{"type":"#minecraft:arrows"}}}]}
            """).get(0);
        assertEquals(2, power.cond().level());
        assertEquals("arrow_base", power.cond().damageKind());

        // C2: Protection (damage that does not bypass invulnerability) and Thorns (chance from the data)
        Effect prot = analyze("minecraft:protection", """
            {"minecraft:damage_protection":[{"effect":{"type":"minecraft:add","value":{"type":"minecraft:linear","base":1,"per_level_above_first":1}},
             "requirements":{"condition":"minecraft:damage_source_properties","predicate":{"tags":[{"id":"minecraft:bypasses_invulnerability","expected":false}]}}}]}
            """).get(0);
        assertEquals(EnchantRules.Category.PROTECTION, prot.category());
        assertTrue(prot.cond().countable());
        Effect thorns = analyze("minecraft:thorns", """
            {"minecraft:post_attack":[{"affected":"attacker","enchanted":"victim","effect":{"type":"minecraft:all_of","effects":[
              {"type":"minecraft:damage_entity","damage_type":"minecraft:thorns","min_damage":1,"max_damage":5},
              {"type":"minecraft:damage_item","amount":2}]},
             "requirements":{"condition":"minecraft:random_chance","chance":{"type":"minecraft:enchantment_level","amount":{"type":"minecraft:linear","base":0.15,"per_level_above_first":0.15}}}}]}
            """).get(0);
        assertEquals("damage_entity", thorns.type());
        assertEquals(0.45F, LevelValues.eval(thorns.cond().chance(), 3), 1e-6F);

        // C3: Smite (target), Feather Falling (damage type), something unknown
        Effect smite = analyze("minecraft:smite", """
            {"minecraft:damage":[{"effect":{"type":"minecraft:add","value":{"type":"minecraft:linear","base":2.5,"per_level_above_first":2.5}},
             "requirements":{"condition":"minecraft:entity_properties","entity":"this","predicate":{"type":"#minecraft:sensitive_to_smite"}}}]}
            """).get(0);
        assertEquals(3, smite.cond().level());
        assertEquals(List.of("statscope.enchantment.condition.undead"), smite.cond().texts());
        Effect ff = analyze("minecraft:feather_falling", """
            {"minecraft:damage_protection":[{"effect":{"type":"minecraft:add","value":3},"requirements":{"condition":"minecraft:damage_source_properties",
             "predicate":{"tags":[{"id":"minecraft:is_fall","expected":true},{"id":"minecraft:bypasses_invulnerability","expected":false}]}}}]}
            """).get(0);
        assertEquals(3, ff.cond().level());
        assertEquals(List.of("statscope.enchantment.condition.fall"), ff.cond().texts());
        assertFalse(ff.cond().unknown());
        Effect odd = analyze("x:y", """
            {"minecraft:damage":[{"effect":{"type":"minecraft:add","value":1},"requirements":{"condition":"minecraft:weather_check","raining":true}}]}
            """).get(0);
        assertEquals(3, odd.cond().level());
        assertTrue(odd.cond().unknown());
    }

    @Test
    void codeOnlyEffects() {
        // component of another mod, an effect type of another mod, and an override of the rule file (Looting)
        assertEquals(EnchantRules.Category.CODE, analyze("apothic_enchanting:berserkers_fury",
            "{\"apothic_enchanting:berserking\":{\"cooldown\":[{\"effect\":{\"type\":\"minecraft:add\",\"value\":900}}]}}").get(0).category());
        assertEquals(EnchantRules.Category.CODE, analyze("tombstone:frostbite",
            "{\"minecraft:post_attack\":[{\"affected\":\"victim\",\"enchanted\":\"attacker\",\"effect\":{\"type\":\"tombstone:apply_stackable_effect\"}}]}")
            .get(0).category());
        assertEquals(EnchantRules.Category.CODE, analyze("minecraft:looting",
            "{\"minecraft:equipment_drops\":[{\"effect\":{\"type\":\"minecraft:add\",\"value\":0.01}}]}").get(0).category());
        Effect attr = analyze("minecraft:power", """
            {"minecraft:attributes":[{"amount":{"type":"minecraft:linear","base":0.08,"per_level_above_first":0.08},"attribute":"ranged_weapon:damage",
              "id":"minecraft:enchantment.power","operation":"add_multiplied_base"}]}
            """).get(0);
        assertEquals(EnchantRules.Category.ATTRIBUTE, attr.category());
        assertEquals("minecraft:enchantment.power", attr.modifierId());
        assertEquals(0.4F, LevelValues.eval(attr.value(), 5), 1e-6F);
    }

    // ------------------------------------------------------------------------------------------------ attack range

    private static AttributeModifier mod(double amount, Operation op) {
        return new AttributeModifier(ResourceLocation.parse("test:range"), amount, op);
    }

    @Test
    void attackRangeThreeCases() {
        // case 3: player range + range bonus (claymore 3 + 0.25), with an affix +2.5
        assertEquals(3.25, AttackRange.compute(3, List.of(), false, 0, 0.25).value(), 1e-9);
        AttackRange.Result lengthy = AttackRange.compute(3, List.of(mod(2.5, Operation.ADD_VALUE)), false, 0, 0.25);
        assertEquals(5.75, lengthy.value(), 1e-9);
        assertEquals(3, lengthy.caseNo());
        assertTrue(lengthy.modifiersWork());
        // case 2: fixed range, modifiers have no effect
        AttackRange.Result fixed = AttackRange.compute(3, List.of(mod(2.5, Operation.ADD_VALUE)), false, 2.25, -0.75);
        assertEquals(2.25, fixed.value(), 1e-9);
        assertFalse(fixed.modifiersWork());
        // case 1: range in the component wins, no range bonus; also over a fixed range
        assertEquals(4.0, AttackRange.compute(3, List.of(mod(1, Operation.ADD_VALUE)), true, 0, 0.25).value(), 1e-9);
        assertEquals(4.0, AttackRange.compute(3, List.of(mod(1, Operation.ADD_VALUE)), true, 4.0, 0.5).value(), 1e-9);
        assertEquals(1, AttackRange.compute(3, List.of(), true, 4.0, 0.5).caseNo());
        // percent modifiers in vanilla order: (3 + 1) * (1 + 0.5) = 6, then +0.25
        assertEquals(6.25, AttackRange.compute(3, List.of(mod(0.5, Operation.ADD_MULTIPLIED_BASE), mod(1, Operation.ADD_VALUE)), false, 0, 0.25)
            .value(), 1e-9);
    }

    // ------------------------------------------------------------------------------------------------ totals

    @Test
    void coreValueWithEnchantmentShare() {
        // claymore: player 1 + 11.5, Sharpness V +3 per hit = 15.5 (measured in phase 3.5)
        assertEquals(15.5, Totals.merged(1, 11.5, List.of(), 3)[0], 1e-9);
        // per hit damage is not multiplied: base 1 + 11.5 with +20% (multiplied base) = 15, then +3
        double[] t = Totals.merged(1, 11.5, List.of(mod(0.2, Operation.ADD_MULTIPLIED_BASE)), 3);
        assertEquals(18.0, t[0], 1e-9);
        assertEquals(12.5, t[1], 1e-9);
        // flat affix +9.5 counts into the multiplied base
        assertEquals((12.5 + 9.5) * 1.2 + 3, Totals.merged(1, 11.5, List.of(mod(9.5, Operation.ADD_VALUE), mod(0.2, Operation.ADD_MULTIPLIED_BASE)), 3)[0], 1e-9);
        // Power V (RWA) folded into "8 Ranged Damage": 11.2 like the game's attribute value
        assertEquals(11.2, Totals.fold(8, 8, Operation.ADD_MULTIPLIED_BASE, 0.4), 1e-9);
        assertEquals(9.6, Totals.fold(8, 8, Operation.ADD_MULTIPLIED_TOTAL, 0.2), 1e-9);
        assertEquals(10, Totals.fold(8, 8, Operation.ADD_VALUE, 2), 1e-9);
    }

    // ------------------------------------------------------------------------------------------------ rule files

    @Test
    void enchantmentRuleFiles() {
        EnchantRules r = RULES.enchantments();
        assertEquals(EnchantRules.Category.DAMAGE, r.category("minecraft:damage"));
        assertEquals(EnchantRules.Category.CODE, r.category("othermod:thing"), "components of other mods: code");
        assertEquals(EnchantRules.Category.FLAG, r.category("minecraft:something_new"), "unknown vanilla component: no number");
        assertEquals(EnchantRules.Category.CODE, r.forcedCategory("minecraft:fortune"));
        assertTrue(r.conditions().size() >= 15);

        List<String> problems = new ArrayList<>();
        RuleSet bad = new RuleSet.Builder().add("bad.json", j("""
            { "format": 1,
              "enchantment_effects": { "minecraft:damage": "damage", "minecraft:knockback": "sideways" },
              "enchantment_conditions": [
                { "id": "ok", "match": { "damage_tag": "minecraft:is_fire" }, "text": "x" },
                { "id": "no_match", "text": "y" },
                { "id": "half_match", "match": { "entity": "this" } },
                { "match": { "damage_direct": true } } ],
              "enchantments": { "minecraft:looting": { "category": "code" }, "minecraft:fortune": { "category": "nope" }, "x:y": 5 } }
            """), problems::add).build();
        assertEquals(EnchantRules.Category.DAMAGE, bad.enchantments().category("minecraft:damage"));
        assertEquals(EnchantRules.Category.FLAG, bad.enchantments().category("minecraft:knockback"), "faulty entry skipped");
        assertEquals(1, bad.enchantments().conditions().size());
        assertEquals(EnchantRules.Category.CODE, bad.enchantments().forcedCategory("minecraft:looting"));
        assertNull(bad.enchantments().forcedCategory("minecraft:fortune"));
        assertEquals(6, problems.size(), problems.toString());

        // merging: a later file overrides by key/id and switches entries off
        RuleSet merged = new RuleSet.Builder()
            .add("a.json", TestData.ruleFile("40_enchantments.json"), problems::add)
            .add("b.json", j("""
                { "format": 1,
                  "enchantment_effects": { "minecraft:knockback": "code" },
                  "enchantment_conditions": [ { "id": "undead", "disabled": true },
                    { "id": "fall", "match": { "damage_tag": "minecraft:is_fall" }, "text": "my.fall" } ],
                  "enchantments": { "minecraft:looting": { "disabled": true } } }
                """), problems::add).build();
        EnchantRules m = merged.enchantments();
        assertEquals(EnchantRules.Category.CODE, m.category("minecraft:knockback"));
        assertTrue(m.conditions().stream().noneMatch(c -> c.id().equals("undead")));
        assertEquals("my.fall", m.conditions().stream().filter(c -> c.id().equals("fall")).findFirst().orElseThrow().text().orElseThrow());
        assertNull(m.forcedCategory("minecraft:looting"));
        assertEquals(EnchantRules.Category.CODE, m.forcedCategory("minecraft:fortune"));
        // Smite then has no known condition: "conditional"
        Effect smite = EnchantAnalyzer.analyze("minecraft:smite", (JsonObject) j("""
            {"minecraft:damage":[{"effect":{"type":"minecraft:add","value":2.5},
             "requirements":{"condition":"minecraft:entity_properties","entity":"this","predicate":{"type":"#minecraft:sensitive_to_smite"}}}]}
            """), m).get(0);
        assertTrue(smite.cond().unknown());
    }
}
