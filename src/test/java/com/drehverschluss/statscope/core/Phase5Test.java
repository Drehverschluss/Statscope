package com.drehverschluss.statscope.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.drehverschluss.statscope.core.compare.CompareResult;
import com.drehverschluss.statscope.core.compare.CompareRules;
import com.drehverschluss.statscope.core.compare.CompareText;
import com.drehverschluss.statscope.core.compare.CompareView;
import com.drehverschluss.statscope.core.compare.Comparison;
import com.drehverschluss.statscope.core.compare.Numbers;
import com.drehverschluss.statscope.core.model.AttributeEntry;
import com.drehverschluss.statscope.core.model.DropReason;
import com.drehverschluss.statscope.core.model.Origin;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.style.StyleOrder;
import com.drehverschluss.statscope.core.text.Texts;
import com.drehverschluss.statscope.core.view.DebugInfo;
import com.drehverschluss.statscope.core.view.TextView;
import com.drehverschluss.statscope.core.view.hybrid.HybridElement;
import com.drehverschluss.statscope.core.view.hybrid.HybridView;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

/** Phase 5: new style fields, the built-in styles, the style switch, the debug key and the fixes of part 0 and part C. */
class Phase5Test {
    private static final String[] BUILT_IN = {"hybrid", "diablo", "poe", "vanilla_plus"};

    private static StyleDef builtIn(String id) {
        return StyleDef.parse(id + ".json", TestData.json("/assets/statscope/statscope/styles/" + id + ".json"), s -> {});
    }

    private static StyleDef parse(String json, List<String> log) {
        return StyleDef.parse("test.json", JsonParser.parseString(json), log::add);
    }

    // ------------------------------------------------------------------------------------------------ style files

    @Test
    void builtInStylesLoadWithoutProblems() {
        for (String id : BUILT_IN) {
            List<String> log = new ArrayList<>();
            StyleDef s = StyleDef.parse(id + ".json", TestData.json("/assets/statscope/statscope/styles/" + id + ".json"), log::add);
            assertTrue(log.isEmpty(), id + ": " + log);
            assertTrue(s.hybrid(), id);
        }
        assertEquals("Diablo", builtIn("diablo").name());
        assertEquals("right", builtIn("diablo").typeLine().status());
        assertEquals("property", builtIn("poe").coreStats().display());
        assertEquals("line", builtIn("vanilla_plus").coreStats().display());
        assertEquals(SectionId.STATUS, builtIn("poe").ruleSections().get("dungeon_difficulty_power_level"));
    }

    @Test
    void oldFileWithoutTheNewFieldsKeepsTheOldBehaviour() {
        List<String> log = new ArrayList<>();
        StyleDef s = parse("{ \"format\": 1, \"name\": \"Old\", \"sections\": [ { \"id\": \"core\", \"align\": \"center\" } ] }", log);
        assertTrue(log.isEmpty(), log.toString());
        assertEquals("below", s.typeLine().status());
        assertTrue(s.typeLine().slot());
        assertEquals("always", s.legendary().name());
        assertEquals("", s.legendary().bullet());
        assertFalse(s.sockets().label());
        assertFalse(s.footer().durabilityLabel());
        assertTrue(s.footer().small());
        assertEquals("line", s.footer().modName());
        assertTrue(s.compare().glyphGap());
        assertEquals("left", s.compare().align());
        assertEquals("statscope.spell", s.spells().labelKey());
        assertEquals("line", s.coreStats().baseValues());
        assertTrue(s.ruleSections().isEmpty());
        assertEquals(0, s.section(SectionId.CORE).indent());
        assertEquals("", s.section(SectionId.CORE).headingRule());
    }

    @Test
    void newFieldsAreRead() {
        List<String> log = new ArrayList<>();
        StyleDef s = parse("""
            { "format": 1,
              "sections": [ { "id": "enchantments", "heading": true, "indent": 4, "heading_key": "x.y", "heading_rule": "enchantment_limit",
                              "heading_rule_key": "statscope.heading.enchantment_slots" } ],
              "type_line": { "status": "lines", "slot": false, "slot_rules": ["curios_slot"] },
              "core_stats": { "display": "property", "base_values": "property" },
              "legendary": { "display": "line", "name": "ctrl", "bullet": "✦ ", "joiner": ": " },
              "sockets": { "display": "symbols", "label": true },
              "footer": { "durability_label": true, "small": false, "mod_name": "right" },
              "spells": { "label_key": "statscope.spell.skill" },
              "colors": { "property_name": "#123456", "property_value": "#ABCDEF" },
              "compare": { "glyph_gap": false, "align": "section", "up": "+" },
              "rule_sections": { "enchantment_limit": "footer" } }
            """, log);
        assertTrue(log.isEmpty(), log.toString());
        StyleDef.SectionStyle e = s.section(SectionId.ENCHANTMENTS);
        assertEquals(4, e.indent());
        assertEquals("x.y", e.headingKey());
        assertEquals("enchantment_limit", e.headingRule());
        assertEquals("lines", s.typeLine().status());
        assertFalse(s.typeLine().slot());
        assertEquals(List.of("curios_slot"), s.typeLine().slotRules());
        assertEquals("property", s.coreStats().baseValues());
        assertFalse(s.legendary().nameShown(false));
        assertTrue(s.legendary().nameShown(true));
        assertEquals("✦ ", s.legendary().bullet());
        assertEquals(StyleDef.Sockets.SYMBOLS, s.sockets().display());
        assertTrue(s.sockets().fromData());
        assertTrue(s.footer().durabilityLabel());
        assertEquals("right", s.footer().modName());
        assertEquals("statscope.spell.skill", s.spells().labelKey());
        assertEquals(0x123456, s.propertyColors().name().getValue());
        assertFalse(s.compare().glyphGap());
        assertEquals("section", s.compare().align());
        assertEquals("+", s.compare().up());
        assertEquals(SectionId.FOOTER, s.ruleSections().get("enchantment_limit"));
        assertEquals("#123456".substring(1), Integer.toHexString(s.propertyColors().name().getValue()));
        // the old colors still come from the same object
        assertNotNull(s.hybridColors().status());
    }

    @Test
    void faultyNewFieldsFallBackAndAreLogged() {
        List<String> log = new ArrayList<>();
        StyleDef s = parse("""
            { "format": 1, "name": "Faulty",
              "type_line": { "status": 5 },
              "rule_sections": { "enchantment_limit": "nowhere" },
              "compare": { "glyph_gap": "no" },
              "sections": [ { "id": "core", "indent": 99 }, { "id": "base" } ],
              "legendary": { "name": "ctrl" } }
            """, log);
        assertEquals(4, log.size(), log.toString());
        assertEquals("below", s.typeLine().status(), "faulty type_line: default");
        assertTrue(s.ruleSections().isEmpty(), "unknown section: default");
        assertTrue(s.compare().glyphGap(), "faulty compare: default");
        assertEquals(1, s.sections().size(), "faulty section entry skipped, the rest stays");
        assertEquals("ctrl", s.legendary().name(), "a valid field next to faulty ones still counts");
        assertEquals("Faulty", s.name());
    }

    // ------------------------------------------------------------------------------------------------ style switch

    @Test
    void styleSwitchOrderAndCycle() {
        List<String> ids = StyleOrder.order(List.of("vanilla_plus", "mine", "hybrid", "poe", "abc", "diablo"));
        assertEquals(List.of("hybrid", "diablo", "poe", "vanilla_plus", "abc", "mine"), ids);
        assertEquals("diablo", StyleOrder.next(ids, "hybrid"));
        assertEquals("hybrid", StyleOrder.next(ids, "mine"), "wraps around");
        assertEquals("hybrid", StyleOrder.next(ids, "gone"), "unknown style: start at the first");
        assertEquals("x", StyleOrder.next(List.of(), "x"));
    }

    // ------------------------------------------------------------------------------------------------ part 0

    @Test
    void percentFormatting() {
        assertEquals("66.7", Numbers.percent(66.666));
        assertEquals("50", Numbers.percent(50.0));
        assertEquals("0.5", Numbers.percent(0.5));
        assertEquals("0", Numbers.percent(0.04));
        assertEquals("-5", Numbers.signedPercent(-5.0));
        assertEquals("+12.5", Numbers.signedPercent(12.5));
    }

    @Test
    void alsoEquippedSummaryWithoutZeros() {
        StyleDef.Compare c = StyleDef.Compare.DEFAULT;
        CompareResult oneNew = new CompareResult(Map.of(), Map.of(), List.of(), 0, 0, 1, 0);
        Component also = CompareText.also(Component.literal("Gold Ring"), oneNew, c, net.minecraft.network.chat.Style.EMPTY);
        Component summary = (Component) ((TranslatableContents) also.getContents()).getArgs()[1];
        String keys = keys(summary);
        assertTrue(keys.contains("statscope.compare.sum.new"), keys);
        assertFalse(keys.contains("sum.better") || keys.contains("sum.worse") || keys.contains("sum.lost"), "no zeros: " + keys);
        Component none = CompareText.summary(CompareResult.NONE, c, net.minecraft.network.chat.Style.EMPTY, true);
        assertTrue(keys(none).contains("statscope.compare.sum.none_short"));
    }

    private static String keys(Component c) {
        StringBuilder sb = new StringBuilder();
        if (c.getContents() instanceof TranslatableContents tc) sb.append(tc.getKey()).append(' ');
        for (Component s : c.getSiblings()) sb.append(keys(s));
        return sb.toString();
    }

    @Test
    void enchantmentWithoutNumberComparesTheLevel() {
        TooltipLine h = enchant("minecraft:looting", "Looting III", 3, null);
        TooltipLine e = enchant("minecraft:looting", "Looting I", 1, null);
        CompareResult r = Comparison.compare(new TooltipModel("melee", List.of(h), false, true), new TooltipModel("melee", List.of(e), false, true), true,
            id -> CompareRules.Polarity.HIGHER);
        CompareResult.Mark m = r.marks().get("ench:minecraft:looting");
        assertEquals("2", m.amount(), "no number at the enchantment: the level");
        assertEquals("Looting I", m.equipped().getString());
    }

    @Test
    void markGlyphGap() {
        CompareResult.Mark m = new CompareResult.Mark(CompareResult.Change.BETTER, "0.3", true);
        assertEquals("▲ 0.3", CompareText.mark(m, StyleDef.Compare.DEFAULT).getString());
        assertEquals("+0.3", CompareText.mark(m, builtIn("poe").compare()).getString());
    }

    // ------------------------------------------------------------------------------------------------ views

    @Test
    void neverWrapsInsideBrackets() {
        StyleDef s = parse("{ \"format\": 1, \"layout\": { \"wrap_width\": 80 } }", new ArrayList<>());
        Component body = Component.literal("When attacked, gain Resistance (00:05) [X 00:12]");
        TooltipLine l = TooltipLine.data(body, SectionId.EFFECTS, "apotheosis", "data:affix", Visibility.ALWAYS)
            .withPayload(new Payload.Paragraph("effect", body, false, null));
        List<String> rows = rows(HybridView.build(model(l), s, opt(null), HybridViewTest.FAKE));
        assertTrue(rows.stream().anyMatch(r -> r.contains("[X 00:12]")), rows.toString());
        assertTrue(rows.stream().noneMatch(r -> r.strip().endsWith("[X") || r.strip().endsWith("(00:05")), rows.toString());
        assertTrue(rows.stream().noneMatch(r -> r.indexOf(Texts.KEEP_SPACE) >= 0), "kept spaces turn back into normal spaces");
    }

    @Test
    void diabloPutsTheEnchantmentSlotsIntoTheFooterAndOnlyThePowerLevelRight() {
        StyleDef s = builtIn("diablo");
        List<HybridElement> els = elements(HybridView.build(model(typeHead(), powerLevel(), limit(), durability()), s, opt(null), HybridViewTest.FAKE));
        HybridElement.Row type = (HybridElement.Row) els.get(0);
        String right = cellsText(type.right());
        assertTrue(right.contains("Power Level: 9"), right);
        assertFalse(right.contains("enchantment_limit"), right);
        String footer = String.join(" ", rows(els));
        assertTrue(footer.indexOf("statscope.durability") < footer.indexOf("modern_enchantments_limiter.tooltip.enchantment_limit"),
            "slots at the end of the footer line: " + footer);
    }

    @Test
    void poeShowsThePowerLevelAsItsOwnGroupAfterTheCoreStats() {
        StyleDef s = builtIn("poe");
        TooltipLine core = stat(SectionId.CORE, "43.7", "Attack Damage", null);
        List<HybridElement> els = elements(HybridView.build(model(typeHead(), core, powerLevel(), limit()), s, opt(null), HybridViewTest.FAKE));
        List<String> rows = rows(els);
        int coreRow = indexOf(rows, "Attack Damage: 43.7"), pl = indexOf(rows, "Power Level: 9");
        assertTrue(coreRow > 0 && pl > coreRow, rows.toString());
        boolean sepBetween = false;
        for (int i = coreRow + 1; i < pl; i++) if (els.get(i) instanceof HybridElement.Separator) sepBetween = true;
        assertTrue(sepBetween, "separator between core stats and status: " + rows);
    }

    @Test
    void poeShowsAbsoluteBaseValuesAsProperties() {
        StyleDef s = builtIn("poe");
        List<String> rows = rows(HybridView.build(model(stat(SectionId.BASE, "5", "Attack Damage", null), stat(SectionId.BASE, "+3", "Armor", null)),
            s, opt(null), HybridViewTest.FAKE));
        assertTrue(rows.stream().anyMatch(r -> r.contains("Attack Damage: 5")), rows.toString());
        assertTrue(rows.stream().anyMatch(r -> r.contains("+3 Armor")), rows.toString());
    }

    @Test
    void vanillaPlusHidesTheSlotLineAndMakesTheSlotsTheHeading() {
        StyleDef s = builtIn("vanilla_plus");
        AttributeEntry entry = new AttributeEntry(ResourceLocation.parse("minecraft:generic.attack_damage"), "curios:ring", null, 8, List.of(), false, false);
        TooltipLine core = stat(SectionId.CORE, "+8%", "Attack Damage", entry);
        TooltipLine slot = TooltipLine.data(Component.literal("Slot: Ring"), SectionId.TYPE, "curios", "curios_slot", Visibility.ALWAYS);
        Component ench = Component.literal("Sharpness V");
        TooltipLine sharp = TooltipLine.data(ench, SectionId.ENCHANTMENTS, "statscope", "data:enchantment", Visibility.ALWAYS)
            .withPayload(new Payload.Enchant(-1, ench, null));
        List<String> rows = rows(HybridView.build(model(typeHead(), slot, core, limit(), sharp), s, opt(null), HybridViewTest.FAKE));
        assertTrue(rows.stream().noneMatch(r -> r.contains("Slot: Ring")), rows.toString());
        int heading = indexOf(rows, "statscope.heading.enchantment_slots");
        assertTrue(heading >= 0 && heading < indexOf(rows, "Sharpness V"), "slots as the heading of the enchantments: " + rows);
        assertTrue(rows.stream().noneMatch(r -> r.contains("modern_enchantments_limiter.tooltip.enchantment_limit")), "not in the type line: " + rows);
    }

    @Test
    void socketMarkersGoToTheRightInTheList() {
        StyleDef s = builtIn("vanilla_plus");
        Component bonus = Component.literal("+8 Armor");
        TooltipLine gem = TooltipLine.data(bonus, SectionId.SOCKETS, "apotheosis", "data:socket", Visibility.ALWAYS)
            .withPayload(new Payload.Gem(ItemStack.EMPTY, bonus)).withIdent(TooltipLine.Ident.of("gem:apotheosis:core/guardian", bonus));
        CompareResult r = new CompareResult(Map.of("gem:apotheosis:core/guardian", new CompareResult.Mark(CompareResult.Change.NEW, null, true)),
            Map.of(), List.of(), 0, 0, 1, 0);
        CompareView cv = new CompareView(CompareView.Mode.INLINE, r, Component.literal("Robe"), true, List.of());
        List<HybridElement> els = elements(HybridView.build(model(gem), s, opt(cv), HybridViewTest.FAKE));
        HybridElement.Row row = null;
        // the untranslated label key is long, so "Armor" wraps to the next row with the fake font; the marker sits on the first
        for (HybridElement e : els) if (e instanceof HybridElement.Row rr && cellsText(rr.cells()).contains("+8") && row == null) row = rr;
        assertNotNull(row, rows(els).toString());
        assertFalse(cellsText(row.cells()).contains("statscope.compare.new"), "not inside the line");
        assertTrue(cellsText(row.right()).contains("statscope.compare.new"), "at the right edge");
    }

    @Test
    void debugKeyShowsRulesIdentsAndDroppedLinesInBothViews() {
        DebugInfo info = new DebugInfo() {
            @Override
            public String fileOf(String ruleId) {
                return ruleId.equals("durability_tooltip") ? "statscope:statscope/rules/30_mods.json" : null;
            }

            @Override
            public String replacedBy(String ruleId) {
                return ruleId.equals("durability_tooltip") ? "statscope:durability" : null;
            }
        };
        TooltipLine core = stat(SectionId.CORE, "43.7", "Attack Damage", null).withIdent(TooltipLine.Ident.of("total:minecraft:generic.attack_damage|merged", null));
        TooltipLine dropped = new TooltipLine(Either.left(Component.literal("Durability: 28 / 55")), SectionId.FOOTER, Origin.KEY, "durabilitytooltip",
            "durability_tooltip", Visibility.ALWAYS, 3, null, false, 0, DropReason.REPLACED, null);
        TooltipLine blank = new TooltipLine(Either.left(Component.empty()), SectionId.OTHER, Origin.KEY, "minecraft", "blank", Visibility.ALWAYS, 4, null,
            false, 0, DropReason.BLANK, null);
        TooltipModel m = model(core, dropped, blank);
        HybridView.Options o = new HybridView.Options(false, false, null, 0, 2, null, info);
        for (List<String> rows : List.of(rows(HybridView.build(m, builtIn("hybrid"), o, HybridViewTest.FAKE)),
            texts(TextView.build(m, builtIn("hybrid").withView(StyleDef.VIEW_TEXT), new TextView.Options(false, false, false, null, null, info))))) {
            String all = String.join(" ", rows);
            assertTrue(all.contains("▸ core"), all);
            assertTrue(all.contains("data:core") && all.contains("id total:minecraft:generic.attack_damage|merged") && all.contains("statscope"), all);
            assertTrue(all.contains("statscope.debug.dropped"), all);
            assertTrue(all.contains("durability_tooltip (30_mods.json)") && all.contains("replaced_by statscope:durability"), all);
            assertTrue(all.contains("statscope.debug.blank"), "empty lines only counted: " + all);
            assertTrue(all.contains("43.7 Attack Damage"), "the line itself is still there");
        }
        // without the debug key nothing of it
        String plain = String.join("\n", rows(HybridView.build(m, builtIn("hybrid"), opt(null), HybridViewTest.FAKE)));
        assertFalse(plain.contains("▸") || plain.contains("statscope.debug"), plain);
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static HybridView.Options opt(CompareView cv) {
        return new HybridView.Options(false, false, null, 0, 2, cv, null);
    }

    private static TooltipModel model(TooltipLine... lines) {
        return new TooltipModel("melee", List.of(lines), false, true);
    }

    private static TooltipLine typeHead() {
        Component main = Component.literal("Legendary Claymore");
        return TooltipLine.data(main, SectionId.TYPE, "statscope", "data:type", Visibility.ALWAYS).withPayload(new Payload.Type(main, null, null));
    }

    private static TooltipLine powerLevel() {
        return TooltipLine.data(Component.literal("Power Level: 9"), SectionId.TYPE, "dungeon_difficulty", "dungeon_difficulty_power_level", Visibility.ALWAYS);
    }

    private static TooltipLine limit() {
        return TooltipLine.data(Component.translatable("modern_enchantments_limiter.tooltip.enchantment_limit", 1, 3), SectionId.TYPE,
            "modern_enchantments_limiter", "enchantment_limit", Visibility.ALWAYS).withOrder(5);
    }

    private static TooltipLine durability() {
        return TooltipLine.data(Component.translatable("statscope.durability", 2031, 2031), SectionId.FOOTER, "statscope", "data:durability",
            Visibility.ALWAYS).withOrder(-10).withPayload(new Payload.Durability(2031, 2031));
    }

    private static TooltipLine stat(SectionId section, String value, String name, AttributeEntry entry) {
        Component text = Component.literal(value + " " + name);
        TooltipLine l = TooltipLine.data(text, section, "statscope", section == SectionId.CORE ? "data:core" : "data:base", Visibility.ALWAYS)
            .withPayload(new Payload.Stat(-1, Component.literal(value), Component.literal(name), text, false));
        return entry != null ? l.withAttribute(entry) : l;
    }

    private static TooltipLine enchant(String id, String name, int level, String value) {
        Component n = Component.literal(name);
        Component v = value == null ? null : Component.literal(value);
        return TooltipLine.data(n, SectionId.ENCHANTMENTS, "statscope", "data:enchantment", Visibility.ALWAYS)
            .withPayload(new Payload.Enchant(-1, n, v)).withIdent(TooltipLine.Ident.of("ench:" + id, n, level));
    }

    private static List<HybridElement> elements(HybridView.Result r) {
        List<HybridElement> out = new ArrayList<>();
        for (Either<FormattedText, TooltipComponent> e : r.elements()) out.add((HybridElement) e.right().orElseThrow());
        return out;
    }

    private static List<String> rows(HybridView.Result r) {
        return rows(elements(r));
    }

    private static List<String> rows(List<HybridElement> els) {
        List<String> out = new ArrayList<>();
        for (HybridElement e : els) {
            if (e instanceof HybridElement.Row row) out.add(cellsText(row.cells()) + (row.right().isEmpty() ? "" : " | " + cellsText(row.right())));
            else if (e instanceof HybridElement.Separator) out.add("──");
            else out.add("");
        }
        return out;
    }

    private static List<String> texts(List<Either<FormattedText, TooltipComponent>> els) {
        List<String> out = new ArrayList<>();
        for (Either<FormattedText, TooltipComponent> e : els) out.add(e.map(FormattedText::getString, c -> "<" + c.getClass().getSimpleName() + ">"));
        return out;
    }

    private static String cellsText(List<HybridElement.Cell> cells) {
        StringBuilder sb = new StringBuilder();
        for (HybridElement.Cell c : cells) if (c.text() != null) sb.append(c.text().getString());
        return sb.toString();
    }

    private static int indexOf(List<String> rows, String part) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).contains(part)) return i;
        return -1;
    }
}
