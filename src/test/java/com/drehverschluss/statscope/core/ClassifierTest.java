package com.drehverschluss.statscope.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.drehverschluss.statscope.core.classify.LineClassifier;
import com.drehverschluss.statscope.core.model.DropReason;
import com.drehverschluss.statscope.core.model.Origin;
import com.drehverschluss.statscope.core.rules.RuleSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Key and block rules against the line assignment of phase 1 (report §9, concept 3). Each expectation is
 * "section rule [visibility] [drop]" for the lines from index 1 on.
 */
class ClassifierTest {
    private static final Set<String> ALL_DATA = Set.of("apotheosis:affixes", "spell_engine:spells", "raritycore:rarity", "statscope:attributes");

    private static List<String> run(String dump, String template, Set<String> data) {
        List<String> problems = new ArrayList<>();
        RuleSet rules = TestData.shippedRules(problems);
        assertTrue(problems.stream().noneMatch(p -> p.contains("skipped")), "shipped rules load without errors: " + problems);
        List<String> out = new ArrayList<>();
        for (LineClassifier.Assignment a : new LineClassifier(rules).classify(TestData.elements(dump), new LineClassifier.Context(template, data))) {
            if (a.drop() == DropReason.BLANK) {
                out.add("BLANK");
                continue;
            }
            String s = a.section().id() + " " + a.ruleId();
            if (a.visibility() != com.drehverschluss.statscope.core.model.Visibility.ALWAYS) s += " " + a.visibility().id();
            if (a.drop() != null) s += " " + a.drop();
            out.add(s);
            if (a.origin() == Origin.UNKNOWN) out.set(out.size() - 1, s + " UNKNOWN");
        }
        return out;
    }

    private static void check(List<String> expected, List<String> actual) {
        assertEquals(expected.size(), actual.size(), "line count\nexpected " + expected + "\nactual   " + actual);
        for (int i = 0; i < expected.size(); i++) assertEquals(expected.get(i), actual.get(i), "line " + (i + 1));
    }

    @Test
    void claymoreWithData() {
        String a = "effects apotheosis_affix REPLACED";
        check(List.of(
            "type raritycore_tier REPLACED", a, a, a, a, a, a,
            "footer apotheosis_durability_bonus",
            "type dungeon_difficulty_power_level",
            "enchantments enchantment",
            "enchantments enchantment_description ctrl",
            "type enchantment_limit",
            "BLANK",
            "type bettercombat_two_handed",
            "base attribute_header",
            "base attribute_header/block", "base attribute_header/block",
            "core attribute_base_value",
            "base attribute_base_value/block", "base attribute_base_value/block", "base attribute_base_value/block",
            "affixes apotheosis_star_attribute REPLACED",
            "sockets test_sockets",
            "BLANK",
            "spells spell_engine_access",
            "spells spell_engine_list REPLACED",
            "spells spell_engine_spell REPLACED",
            "spells spell_engine_tooltip REPLACED",
            "footer durability_tooltip"), run("claymore", "melee", ALL_DATA));
    }

    @Test
    void claymoreWithoutDataKeepsEverything() {
        List<String> r = run("claymore", "melee", Set.of());
        assertTrue(r.stream().noneMatch(s -> s.contains("REPLACED") || s.contains("DROPPED") || s.contains("UNKNOWN")), r.toString());
        assertEquals("effects apotheosis_affix", r.get(1));
        assertEquals("affixes apotheosis_star_attribute", r.get(21));
    }

    @Test
    void claymoreAltSpellDetailsFollowTheSpell() {
        List<String> r = run("claymore-alt", "melee", ALL_DATA);
        assertEquals("spells spell_engine_spell REPLACED", r.get(26));
        for (int i = 27; i <= 30; i++) assertEquals("spells spell_engine_spell/block REPLACED", r.get(i), "detail line " + (i + 1));
        assertEquals("footer durability_tooltip", r.get(31));
    }

    @Test
    void robe() {
        String a = "effects apotheosis_affix REPLACED";
        check(List.of(
            "type raritycore_tier REPLACED", a, a, a,
            "footer apotheosis_durability_bonus",
            "malice apotheosis_touched_by_malice",
            "type dungeon_difficulty_power_level",
            "type enchantment_limit",
            "BLANK",
            "base attribute_header",
            "base attribute_header/block", "base attribute_header/block", "base attribute_header/block", "base attribute_header/block",
            "base attribute_modifier", "base attribute_modifier",
            "base attribute_modifier/block",
            "sockets test_sockets",
            "BLANK",
            "set_bonus spell_engine_set",
            "set_bonus spell_engine_set/block ctrl", "set_bonus spell_engine_set/block ctrl",
            "set_bonus spell_engine_set/block ctrl", "set_bonus spell_engine_set/block ctrl",
            "set_bonus spell_engine_set_bonus", "set_bonus spell_engine_set_bonus",
            "footer durability_tooltip"), run("robe", "caster_armor", ALL_DATA));
    }

    @Test
    void activeSetBonusRebuiltAsLiteralStaysVisible() {
        // Spell Engine's active bonus line after Icon Leading Tooltip: a plain literal right after the set pieces
        java.util.List<com.mojang.datafixers.util.Either<net.minecraft.network.chat.FormattedText, net.minecraft.world.inventory.tooltip.TooltipComponent>> el =
            new java.util.ArrayList<>(TestData.elements("robe").subList(18, 24));
        el.add(com.mojang.datafixers.util.Either.left(net.minecraft.network.chat.Component.literal("(2) Set: +10% Arcane Spell Power")));
        List<String> problems = new ArrayList<>();
        var r = new LineClassifier(TestData.shippedRules(problems)).classify(el, new LineClassifier.Context("caster_armor", ALL_DATA));
        assertEquals("spell_engine_set", r.get(1).ruleId());
        assertEquals(com.drehverschluss.statscope.core.model.Visibility.CTRL, r.get(2).visibility(), "set piece with item key");
        assertEquals(com.drehverschluss.statscope.core.model.Visibility.ALWAYS, r.get(6).visibility(), "literal bonus line");
    }

    @Test
    void ring() {
        check(List.of("type raritycore_tier REPLACED", "type dungeon_difficulty_power_level", "BLANK", "base attribute_header",
            "base attribute_header/block"), run("ring", "jewelry", ALL_DATA));
    }

    @Test
    void pickaxe() {
        String a = "effects apotheosis_affix REPLACED";
        check(List.of(
            "type raritycore_tier REPLACED", a, a, a,
            "footer apotheosis_durability_bonus",
            "type dungeon_difficulty_power_level",
            "type enchantment_limit",
            "BLANK",
            "base attribute_header",
            "base attribute_header/block", "base attribute_header/block", "base attribute_header/block",
            "base attribute_header/block", "base attribute_header/block", "base attribute_header/block",
            "sockets test_sockets",
            "footer durability_tooltip"), run("pickaxe", "tool", ALL_DATA));
    }

    @Test
    void ironSwordAndDiamondChest() {
        check(List.of("type raritycore_tier REPLACED", "type dungeon_difficulty_power_level", "BLANK", "base attribute_header",
            "base attribute_header/block", "base attribute_header/block", "core attribute_base_value", "BLANK",
            "spells spell_engine_access", "spells spell_engine_list REPLACED", "spells spell_engine_spell REPLACED",
            "spells spell_engine_tooltip REPLACED", "footer durability_tooltip"), run("iron_sword", "melee", ALL_DATA));
        check(List.of("type raritycore_tier REPLACED", "type dungeon_difficulty_power_level", "BLANK", "base attribute_header",
            "base attribute_header/block", "base attribute_header/block", "footer durability_tooltip"), run("diamond_chest", "armor", ALL_DATA));
    }

    @Test
    void attackRangeIsBaseOutsideMelee() {
        List<String> r = run("iron_sword", "tool", ALL_DATA);
        assertEquals("base attribute_base_value", r.get(6));
    }

    @Test
    void nothingEndsUpInOther() {
        for (String[] d : new String[][] {{"claymore", "melee"}, {"robe", "caster_armor"}, {"ring", "jewelry"}, {"pickaxe", "tool"},
            {"iron_sword", "melee"}, {"diamond_chest", "armor"}, {"claymore-alt", "melee"}}) {
            List<String> r = run(d[0], d[1], ALL_DATA);
            assertTrue(r.stream().noneMatch(s -> s.startsWith("other ")), d[0] + ": " + r);
        }
    }
}
