package com.drehverschluss.statscope.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.drehverschluss.statscope.core.compare.CompareResult;
import com.drehverschluss.statscope.core.compare.CompareResult.Change;
import com.drehverschluss.statscope.core.compare.CompareRules;
import com.drehverschluss.statscope.core.compare.CompareView;
import com.drehverschluss.statscope.core.compare.Comparison;
import com.drehverschluss.statscope.core.compare.Numbers;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.rules.RuleSet;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.view.TextView;
import com.drehverschluss.statscope.core.view.hybrid.HybridElement;
import com.drehverschluss.statscope.core.view.hybrid.HybridView;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.junit.jupiter.api.Test;

/** Phase 4: comparison model, partner and polarity rules, the compare style fields and the markers in both views. */
class CompareTest {
    private static final Function<String, CompareRules.Polarity> POL = id -> id.equals("ranged_weapon:pull_time")
        ? CompareRules.Polarity.LOWER : CompareRules.Polarity.HIGHER;

    // ------------------------------------------------------------------------------------------------ line helpers

    private static TooltipLine total(SectionId section, String attr, String op, String value, String name) {
        Component text = Component.literal(value + " " + name);
        return TooltipLine.data(text, section, "statscope", section == SectionId.CORE ? "data:core" : "data:base", Visibility.ALWAYS)
            .withPayload(new Payload.Stat(-1, Component.literal(value), Component.literal(name), text, false))
            .withIdent(TooltipLine.Ident.of("total:" + attr + "|" + op, text));
    }

    private static TooltipLine affixStat(String affix, String attr, String op, String value, String name) {
        Component text = Component.literal(value + " " + name);
        String key = attr + "|" + op;
        return TooltipLine.data(text, SectionId.AFFIXES, "statscope", "data:affix_stat", Visibility.ALWAYS)
            .withPayload(new Payload.Stat(-1, Component.literal(value), Component.literal(name), text, false))
            .withIdent(new TooltipLine.Ident("affix_stat:" + affix + "|" + key, "stat:" + key, text));
    }

    private static TooltipLine effect(String affix, String name, String body) {
        Component b = Component.literal(body);
        return TooltipLine.data(b, SectionId.EFFECTS, "apotheosis", "data:affix", Visibility.ALWAYS)
            .withPayload(new Payload.Paragraph("effect", b, false, null)).withIdent(TooltipLine.Ident.of("affix:" + affix, Component.literal(name)));
    }

    private static List<TooltipLine> legendary(String affix, String name, String body) {
        Component n = Component.literal(name), b = Component.literal(body);
        return List.of(
            TooltipLine.data(n, SectionId.LEGENDARY, "apotheosis", "data:affix_name", Visibility.ALWAYS)
                .withPayload(new Payload.Paragraph("legendary_name", n, false, null)).withIdent(TooltipLine.Ident.of("affix:" + affix, n)),
            TooltipLine.data(b, SectionId.LEGENDARY, "apotheosis", "data:affix", Visibility.ALWAYS)
                .withPayload(new Payload.Paragraph("legendary_text", b, false, null)).withIdent(TooltipLine.Ident.of("affix:" + affix + "#text", n)));
    }

    private static TooltipLine enchant(String id, String name, int level, String value) {
        Component v = Component.literal(value);
        return TooltipLine.data(Component.literal(name + "  " + value), SectionId.ENCHANTMENTS, "statscope", "data:enchantment", Visibility.ALWAYS)
            .withPayload(new Payload.Enchant(-1, Component.literal(name), v)).withIdent(TooltipLine.Ident.of("ench:" + id, Component.literal(name), level));
    }

    private static List<TooltipLine> set(String id, String name, int worn, int total, int... bonuses) {
        List<TooltipLine> out = new ArrayList<>();
        Component n = Component.literal(name);
        out.add(TooltipLine.data(n, SectionId.SET_BONUS, "spell_engine", "data:set", Visibility.ALWAYS)
            .withPayload(new Payload.SetBonus(n, worn, total)).withIdent(TooltipLine.Ident.of("set:" + id, n, worn)));
        for (int b : bonuses) {
            Component t = Component.literal("(" + b + ") bonus " + b);
            out.add(TooltipLine.data(t, SectionId.SET_BONUS, "spell_engine", "data:set_bonus", Visibility.ALWAYS).withOrder(10)
                .withPayload(new Payload.Paragraph(worn >= b ? "set_active" : "set_inactive", t, false, null))
                .withIdent(TooltipLine.Ident.of("set_bonus:" + id + "#" + b, n, b)));
        }
        return out;
    }

    private static TooltipModel model(List<TooltipLine> lines) {
        return new TooltipModel("melee", lines, false, true);
    }

    @SafeVarargs
    private static List<TooltipLine> lines(Object... parts) {
        List<TooltipLine> out = new ArrayList<>();
        for (Object o : parts) {
            if (o instanceof TooltipLine l) out.add(l);
            else if (o instanceof List<?> list) for (Object x : list) out.add((TooltipLine) x);
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ numbers

    @Test
    void shownNumbersAndPrecision() {
        assertEquals("38", Numbers.difference(Numbers.first("+70%"), Numbers.first("+32%")));
        assertEquals("0.30", Numbers.difference(Numbers.first("24.77"), Numbers.first("24.47")));
        assertEquals("0.25", Numbers.difference(Numbers.first("4.25"), Numbers.first("4.5")));
        assertEquals("3", Numbers.difference(Numbers.first("+19.5%"), Numbers.first("+16.5%")), "percent: whole numbers without decimals");
        assertEquals("16.7", Numbers.difference(Numbers.first("+66.67%"), Numbers.first("+50%")), "percent: at most one decimal");
        assertNull(Numbers.difference(Numbers.first("30.7"), Numbers.first("30.70")), "same shown value: no marker");
        assertEquals(-46, Numbers.first("-46% Gravity").value(), 1e-9);
        assertEquals("Attacks have a # chance to hit # enemies", Numbers.template("Attacks have a 55% chance to hit 5 enemies"));
    }

    // ------------------------------------------------------------------------------------------------ model

    @Test
    void valuesNewAndLost() {
        TooltipModel hovered = model(lines(
            total(SectionId.CORE, "minecraft:generic.attack_damage", "merged", "24.77", "Attack Damage"),
            affixStat("apotheosis:melee/attribute/intricate", "crit:chance", "add_multiplied_base", "+70%", "Crit Chance"),
            affixStat("apotheosis:melee/attribute/arcane", "spell_power:arcane", "add_value", "+4", "Arcane Spell Power"),
            effect("apotheosis:melee/mob_effect/bleeding", "Bleeding", "On hit, inflict Bleeding"),
            enchant("minecraft:sharpness", "Sharpness V", 5, "+3 Attack Damage")));
        TooltipModel equipped = model(lines(
            total(SectionId.CORE, "minecraft:generic.attack_damage", "merged", "24.47", "Attack Damage"),
            affixStat("apotheosis:melee/attribute/intricate", "crit:chance", "add_multiplied_base", "+32%", "Crit Chance"),
            affixStat("apotheosis:melee/attribute/overheal", "x:overheal", "add_multiplied_base", "+20%", "Overheal"),
            effect("apotheosis:melee/mob_effect/pinata", "Loot Piñata", "Drops loot"),
            effect("apotheosis:melee/mob_effect/weakening", "Weakness", "On hit, inflict Weakness"),
            enchant("minecraft:sharpness", "Sharpness III", 3, "+2 Attack Damage")));
        CompareResult r = Comparison.compare(hovered, equipped, true, POL);

        CompareResult.Mark core = r.marks().get("total:minecraft:generic.attack_damage|merged");
        assertEquals(Change.BETTER, core.change());
        assertEquals("0.30", core.amount());
        CompareResult.Mark crit = r.marks().get("affix_stat:apotheosis:melee/attribute/intricate|crit:chance|add_multiplied_base");
        assertEquals("38", crit.amount(), "percent values: points of the shown number");
        assertEquals(Change.NEW, r.marks().get("affix_stat:apotheosis:melee/attribute/arcane|spell_power:arcane|add_value").change());
        assertEquals(Change.NEW, r.marks().get("affix:apotheosis:melee/mob_effect/bleeding").change());
        CompareResult.Mark sharp = r.marks().get("ench:minecraft:sharpness");
        assertEquals("1", sharp.amount(), "enchantments: difference of the number (+3 against +2), not of the level");
        assertEquals(Change.BETTER, sharp.change());
        assertEquals("Sharpness III (+2 Attack Damage)", sharp.equipped().getString(), "info key: what the equipped item has");

        assertEquals(1, r.lost().get(SectionId.AFFIXES).size());
        assertEquals("+20% Overheal", r.lost().get(SectionId.AFFIXES).get(0).name().getString());
        assertEquals(2, r.lost().get(SectionId.EFFECTS).size());
        assertEquals(3, r.better());
        assertEquals(0, r.worse());
        assertEquals(2, r.added());
        assertEquals(3, r.removed());
    }

    @Test
    void polarityAndStatAffixFallback() {
        TooltipModel hovered = model(lines(total(SectionId.CORE, "ranged_weapon:pull_time", "merged", "1.5", "sec Pull Time"),
            affixStat("apotheosis:bow/attribute/a", "minecraft:generic.luck", "add_value", "+3", "Luck")));
        TooltipModel equipped = model(lines(total(SectionId.CORE, "ranged_weapon:pull_time", "merged", "1", "sec Pull Time"),
            affixStat("apotheosis:melee/attribute/b", "minecraft:generic.luck", "add_value", "+5", "Luck")));
        CompareResult r = Comparison.compare(hovered, equipped, true, POL);
        CompareResult.Mark pull = r.marks().get("total:ranged_weapon:pull_time|merged");
        assertEquals(Change.WORSE, pull.change(), "pull time: lower is better");
        assertTrue(pull.up());
        CompareResult.Mark luck = r.marks().get("affix_stat:apotheosis:bow/attribute/a|minecraft:generic.luck|add_value");
        assertNotNull(luck, "another affix id with the same attribute matches in the second pass");
        assertEquals(Change.WORSE, luck.change());
        assertTrue(r.lost().isEmpty());

        TooltipModel neutral = model(lines(total(SectionId.BASE, "x:neutral", "add_value", "+3", "N")));
        TooltipModel neutralE = model(lines(total(SectionId.BASE, "x:neutral", "add_value", "+1", "N")));
        assertEquals(Change.CHANGED, Comparison.compare(neutral, neutralE, true, id -> CompareRules.Polarity.NEUTRAL)
            .marks().get("total:x:neutral|add_value").change());
    }

    @Test
    void legendaryNumbersFromTheSameAffix() {
        TooltipModel hovered = model(lines(legendary("apotheosis:melee/cleaving", "Cleaving", "Attacks have a 55% chance to also hit up to 5 nearby enemies.")));
        TooltipModel equipped = model(lines(legendary("apotheosis:melee/cleaving", "Cleaving", "Attacks have a 50% chance to also hit up to 5 nearby enemies.")));
        CompareResult.Mark m = Comparison.compare(hovered, equipped, true, POL).marks().get("affix:apotheosis:melee/cleaving");
        assertEquals("5%", m.amount());
        assertEquals(Change.BETTER, m.change());
        // a different text: entry kept, no marker
        TooltipModel other = model(lines(legendary("apotheosis:melee/cleaving", "Cleaving", "Something else 55%")));
        assertNull(Comparison.compare(other, equipped, true, POL).marks().get("affix:apotheosis:melee/cleaving"));
        // lost legendary power keeps its description
        CompareResult lost = Comparison.compare(model(List.of()), equipped, true, POL);
        assertEquals("Attacks have a 50% chance to also hit up to 5 nearby enemies.",
            ((Payload.Paragraph) lost.lost().get(SectionId.LEGENDARY).get(0).detail().payload()).body().getString());
    }

    @Test
    void setSwap() {
        // wearing Astral 2/4 (the replaced chest is Astral), hovering Rimeweave (1/4 worn)
        TooltipModel hovered = model(set("rimeweave", "Rimeweave", 1, 4, 2, 4));
        TooltipModel equipped = model(set("astral", "Astral Regalia", 2, 4, 2, 4));
        CompareResult r = Comparison.compare(hovered, equipped, true, POL);
        assertEquals(2, r.sets().size());
        CompareResult.SetChange gain = r.sets().get(0), loss = r.sets().get(1);
        assertTrue(gain.ofHovered());
        assertEquals(1, gain.before());
        assertEquals(2, gain.after());
        assertEquals(1, gain.gained().size(), "(2) bonus becomes active");
        assertEquals(Change.NEW, r.marks().get("set_bonus:rimeweave#2").change());
        assertFalse(loss.ofHovered());
        assertEquals("2 → 1", loss.before() + " → " + loss.after());
        assertEquals(1, loss.lostBonus().size(), "(2) bonus of Astral stops");
        // same set in the same slot: no change
        assertTrue(Comparison.compare(model(set("astral", "Astral Regalia", 2, 4, 2)), equipped, true, POL).sets().isEmpty());
    }

    @Test
    void freeRingSlotLosesNothing() {
        TooltipModel hovered = model(lines(total(SectionId.CORE, "a:x", "add_value", "+8%", "Attack")));
        TooltipModel equipped = model(lines(total(SectionId.CORE, "a:y", "add_value", "+4%", "Crit"), set("s", "S", 2, 4, 2)));
        CompareResult free = Comparison.compare(hovered, equipped, false, POL);
        assertTrue(free.lost().isEmpty(), "a ring into a free slot replaces nothing");
        assertTrue(free.sets().isEmpty());
        assertEquals(1, free.added());
        CompareResult full = Comparison.compare(hovered, equipped, true, POL);
        assertEquals(1, full.removed());
        assertEquals(1, full.sets().size());
    }

    // ------------------------------------------------------------------------------------------------ rules, mode, style

    @Test
    void partnerRulesAndPolarity() {
        List<String> problems = new ArrayList<>();
        RuleSet shipped = TestData.shippedRules(problems);
        assertTrue(problems.stream().noneMatch(p -> p.contains("compare")), problems.toString());
        CompareRules c = shipped.compare();
        assertEquals(List.of("mainhand", "offhand"), c.partner("melee").slots());
        assertEquals(CompareRules.Match.TOOL_KIND, c.partner("tool").match());
        assertEquals(List.of("offhand", "mainhand"), c.partner("shield").slots());
        assertEquals(List.of("curios"), c.partner("jewelry").slots());
        assertEquals(CompareRules.Polarity.LOWER, c.polarityOf("ranged_weapon:pull_time"));
        assertNull(c.polarityOf("minecraft:generic.armor"));

        List<String> bad = new ArrayList<>();
        RuleSet merged = new RuleSet.Builder().add("a.json", TestData.ruleFile("50_compare.json"), s -> {})
            .add("b.json", JsonParser.parseString("""
                { "format": 1, "compare": {
                    "partners": { "tool": { "slots": ["mainhand"], "match": "template" }, "melee": { "match": "nonsense" }, "x": 3 },
                    "polarity": { "minecraft:generic.armor": "lower", "y:z": "sideways" } } }
                """), bad::add).build();
        assertEquals(CompareRules.Match.TEMPLATE, merged.compare().partner("tool").match(), "later file overrides by template");
        assertEquals(List.of("mainhand", "offhand"), merged.compare().partner("melee").slots(), "faulty entry skipped, earlier one kept");
        assertEquals(CompareRules.Polarity.LOWER, merged.compare().polarityOf("minecraft:generic.armor"));
        assertNull(merged.compare().polarityOf("y:z"));
        assertEquals(3, bad.size(), bad.toString());
    }

    @Test
    void modeIds() {
        assertEquals(CompareView.Mode.SIDE_BY_SIDE, CompareView.Mode.byId("side_by_side"));
        assertEquals(CompareView.Mode.INLINE, CompareView.Mode.byId("unknown"));
        assertEquals(CompareView.Mode.OFF, CompareView.Mode.SIDE_BY_SIDE.next());
        assertTrue(new CompareView(CompareView.Mode.SIDE_BY_SIDE, CompareResult.NONE, null, true, List.of()).allSections());
        assertFalse(new CompareView(CompareView.Mode.COMPACT, CompareResult.NONE, null, true, List.of()).allSections());
    }

    @Test
    void compareStyleFields() {
        List<String> problems = new ArrayList<>();
        StyleDef shipped = StyleDef.parse("hybrid.json", TestData.json("/assets/statscope/statscope/styles/hybrid.json"), problems::add);
        assertTrue(problems.isEmpty(), problems.toString());
        assertEquals(0x7BC96F, shipped.compare().better().getValue());
        assertEquals("▼", shipped.compare().down());
        // an old file without the block keeps the defaults
        StyleDef old = StyleDef.parse("old.json", JsonParser.parseString("{ \"format\": 1, \"name\": \"Old\" }"), s -> {});
        assertEquals(StyleDef.Compare.DEFAULT, old.compare());
        // a faulty block falls back to the defaults and is logged
        List<String> bad = new ArrayList<>();
        StyleDef broken = StyleDef.parse("bad.json", JsonParser.parseString("{ \"format\": 1, \"compare\": { \"better\": \"green-ish\", \"up\": \"+\" } }"), bad::add);
        assertEquals(StyleDef.Compare.DEFAULT, broken.compare());
        assertEquals(1, bad.size(), bad.toString());
        StyleDef custom = StyleDef.parse("ok.json", JsonParser.parseString("{ \"format\": 1, \"compare\": { \"up\": \"+\", \"new_badge\": false } }"), s -> {});
        assertEquals("+", custom.compare().up());
        assertFalse(custom.compare().newBadge());
    }

    // ------------------------------------------------------------------------------------------------ views

    private static StyleDef style() {
        return StyleDef.parse("hybrid.json", TestData.json("/assets/statscope/statscope/styles/hybrid.json"), s -> {});
    }

    private static String rowText(HybridElement e) {
        if (!(e instanceof HybridElement.Row r)) return "";
        StringBuilder sb = new StringBuilder();
        for (HybridElement.Cell c : r.cells()) if (c.text() != null) sb.append(c.text().getString());
        if (!r.right().isEmpty()) {
            sb.append(" |");
            for (HybridElement.Cell c : r.right()) if (c.text() != null) sb.append(" ").append(c.text().getString());
        }
        return sb.toString();
    }

    @Test
    void markersInTheHybridView() {
        TooltipModel hovered = model(lines(
            total(SectionId.CORE, "minecraft:generic.attack_damage", "merged", "24.77", "Attack Damage"),
            affixStat("apotheosis:melee/attribute/intricate", "crit:chance", "add_multiplied_base", "+70%", "Crit Chance"),
            affixStat("apotheosis:melee/attribute/arcane", "spell_power:arcane", "add_value", "+4", "Arcane Spell Power")));
        TooltipModel equipped = model(lines(
            total(SectionId.CORE, "minecraft:generic.attack_damage", "merged", "24.47", "Attack Damage"),
            affixStat("apotheosis:melee/attribute/intricate", "crit:chance", "add_multiplied_base", "+32%", "Crit Chance"),
            affixStat("apotheosis:melee/attribute/overheal", "x:overheal", "add_multiplied_base", "+20%", "Overheal")));
        CompareResult r = Comparison.compare(hovered, equipped, true, POL);
        CompareView cv = new CompareView(CompareView.Mode.INLINE, r, Component.literal("Old Claymore"), true, List.of());
        HybridView.Result res = HybridView.build(hovered, style(), new HybridView.Options(false, false, null, 100, 0, cv), HybridViewTest.FAKE);
        List<String> rows = new ArrayList<>();
        for (Either<FormattedText, TooltipComponent> e : res.elements()) rows.add(rowText((HybridElement) e.right().orElseThrow()));
        String all = String.join("\n", rows);
        assertTrue(all.contains("vs. equipped: Old Claymore") || all.contains("statscope.compare.vs"), all);
        assertTrue(all.contains("24.77 Attack Damage ▲ 0.30"), "core marker right behind the big value:\n" + all);
        assertTrue(all.contains("+70% Crit Chance | ▲ 38"), "right-aligned marker:\n" + all);
        assertTrue(rows.stream().anyMatch(s -> s.contains("+4 Arcane Spell") && s.contains("| ") && (s.endsWith("new") || s.endsWith("statscope.compare.new"))), all);
        assertTrue(all.contains("+20% Overheal") || all.contains("statscope.compare.lost.one"), "collapsed lost line:\n" + all);
        // a right-aligned marker widens the layout, never overlaps
        for (Either<FormattedText, TooltipComponent> e : res.elements()) {
            HybridElement el = (HybridElement) e.right().orElseThrow();
            assertTrue(el.naturalWidth() <= res.layout().width());
        }
        // compact: only the core stat is marked, the summary is there
        CompareView compact = new CompareView(CompareView.Mode.COMPACT, r, Component.literal("Old Claymore"), true, List.of());
        HybridView.Result c = HybridView.build(hovered, style(), new HybridView.Options(false, false, null, 100, 0, compact), HybridViewTest.FAKE);
        List<String> crows = new ArrayList<>();
        for (Either<FormattedText, TooltipComponent> e : c.elements()) crows.add(rowText((HybridElement) e.right().orElseThrow()));
        String call = String.join("\n", crows);
        assertTrue(call.contains("▲ 0.30"), call);
        assertFalse(call.contains("▲ 38"), call);
        assertFalse(call.contains("Overheal"), call);
        // nothing comparable
        HybridView.Result n = HybridView.build(hovered, style(), new HybridView.Options(false, false, null, 100, 0,
            CompareView.nothing(CompareView.Mode.INLINE)), HybridViewTest.FAKE);
        assertTrue(rowText((HybridElement) n.elements().get(0).right().orElseThrow()).contains("compare.nothing")
            || rowText((HybridElement) n.elements().get(0).right().orElseThrow()).contains("Nothing comparable"));
    }

    @Test
    void markersInTheTextView() {
        TooltipModel hovered = model(lines(total(SectionId.BASE, "minecraft:generic.armor", "add_value", "+3", "Armor")));
        TooltipModel equipped = model(lines(total(SectionId.BASE, "minecraft:generic.armor", "add_value", "+5", "Armor"),
            total(SectionId.BASE, "minecraft:generic.luck", "add_value", "+1", "Luck")));
        CompareResult r = Comparison.compare(hovered, equipped, true, POL);
        CompareView cv = new CompareView(CompareView.Mode.INLINE, r, Component.literal("Old"), true, List.of());
        List<String> out = new ArrayList<>();
        for (var e : TextView.build(hovered, style().withView(StyleDef.VIEW_TEXT), new TextView.Options(false, false, false, null, cv))) {
            out.add(e.map(FormattedText::getString, x -> "<c>"));
        }
        String all = String.join("\n", out);
        assertTrue(all.contains("+3 Armor ▼ 2"), all);
        assertTrue(all.contains("+1 Luck") || all.contains("statscope.compare.lost.one"), all);
    }
}
