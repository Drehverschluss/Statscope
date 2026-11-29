package com.drehverschluss.statscope.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.rules.RuleSet;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.text.Texts;
import com.drehverschluss.statscope.core.view.hybrid.HybridElement;
import com.drehverschluss.statscope.core.view.hybrid.HybridView;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;

/** Phase 6.5: rarity in the head, jewelry without a core stat, wrapping at the separators. */
class Phase65Test {
    private static final String[] STYLES = {"hybrid", "diablo", "poe", "vanilla_plus"};

    private static StyleDef builtIn(String id) {
        return StyleDef.parse(id + ".json", TestData.json("/assets/statscope/statscope/styles/" + id + ".json"), s -> {});
    }

    private static StyleDef style(String json) {
        return StyleDef.parse("test.json", JsonParser.parseString(json), s -> {});
    }

    /** "Legendary ★★★★★" | "Main Hand" as the type line builder makes it. */
    private static TooltipLine type() {
        TextColor gold = TextColor.fromRgb(0xF0A43A);
        MutableComponent tier = Component.empty().append(Component.literal("Legendary").withStyle(Style.EMPTY.withColor(gold))).append(" ")
            .append(Component.literal("★★★★★"));
        Component rest = Component.literal("Main Hand").withStyle(Style.EMPTY.withColor(gold));
        Component restGray = Component.literal("Main Hand");
        MutableComponent text = Component.empty().append(tier).append(" · ").append(rest);
        return TooltipLine.data(text, SectionId.TYPE, "statscope", "data:type", Visibility.ALWAYS)
            .withPayload(new Payload.Type(Component.literal("Legendary"), Component.literal("★★★★★"), gold, tier, rest, restGray, true));
    }

    private static TooltipLine twoHanded() {
        return TooltipLine.data(Component.literal("Two-Handed"), SectionId.TYPE, "bettercombat", "bettercombat_two_handed", Visibility.ALWAYS)
            .withJoin(true);
    }

    private static TooltipModel model(TooltipLine... lines) {
        return new TooltipModel("melee", List.of(lines), false, true);
    }

    private static HybridView.Options opt(boolean header, int width) {
        return new HybridView.Options(false, false, null, width, 2, null, null, header, 25);
    }

    private static List<String> rows(HybridView.Result r) {
        List<String> out = new ArrayList<>();
        for (var e : r.elements()) {
            if (e.right().orElse(null) instanceof HybridElement.Row row) {
                StringBuilder sb = new StringBuilder();
                for (HybridElement.Cell c : row.cells()) if (c.text() != null) sb.append(c.text().getString());
                if (!row.right().isEmpty()) {
                    sb.append(" | ");
                    for (HybridElement.Cell c : row.right()) if (c.text() != null) sb.append(c.text().getString());
                }
                out.add(sb.toString());
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ rarity in the head

    @Test
    void tierGoesIntoTheHead() {
        for (String id : STYLES) {
            HybridView.Result r = HybridView.build(model(type(), twoHanded()), builtIn(id), opt(true, 100), HybridViewTest.FAKE);
            assertNotNull(r.layout().headerLine(), id);
            assertEquals("Legendary ★★★★★", r.layout().headerLine().getString(), id);
            String all = String.join("\n", rows(r));
            assertFalse(all.contains("Legendary"), id + ": the tier is not in the type line any more: " + all);
            assertTrue(all.contains("Two-Handed"), id + ": the type line keeps Two-Handed: " + all);
        }
        // Path of Exile centers it, the others follow Tooltip Overhaul
        HybridView.Result poe = HybridView.build(model(type()), builtIn("poe"), opt(true, 100), HybridViewTest.FAKE);
        assertEquals("middle", poe.layout().headerAlign());
        HybridView.Result hy = HybridView.build(model(type()), builtIn("hybrid"), opt(true, 100), HybridViewTest.FAKE);
        assertEquals("", hy.layout().headerAlign());
    }

    @Test
    void headWidthCountsTheTierLine() {
        // "Legendary ★★★★★" = 15 characters = 90 px with the fake font, plus the indent of 25
        HybridView.Result r = HybridView.build(model(type()), builtIn("diablo"), opt(true, 10), HybridViewTest.FAKE);
        assertTrue(r.layout().width() >= 115, "width " + r.layout().width());
    }

    @Test
    void fallbackKeepsTheTierInTheTypeLine() {
        for (String id : STYLES) {
            // no Tooltip Overhaul (or switched off, or the mixin did not apply): header option false
            HybridView.Result r = HybridView.build(model(type(), twoHanded()), builtIn(id), opt(false, 100), HybridViewTest.FAKE);
            assertNull(r.layout().headerLine(), id);
            String first = rows(r).get(0);
            assertTrue(first.startsWith("Legendary ★★★★★"), id + ": " + first);
        }
        // the style can say no as well
        StyleDef off = style("""
            { "format": 1, "rarity": { "in_header": false } }
            """);
        HybridView.Result r = HybridView.build(model(type()), off, opt(true, 100), HybridViewTest.FAKE);
        assertNull(r.layout().headerLine());
        assertTrue(rows(r).get(0).startsWith("Legendary ★★★★★ · Main Hand"), rows(r).get(0));
    }

    @Test
    void itemKindStyleField() {
        for (String id : STYLES) assertFalse(builtIn(id).rarity().itemKind(), id + ": no item kind in the built-in styles");
        assertTrue(builtIn("vanilla_plus").rarity().brackets(), "Vanilla+ keeps RarityCore's brackets");
        assertFalse(builtIn("hybrid").rarity().brackets());
        assertTrue(style("""
            { "format": 1, "rarity": { "item_kind": true } }
            """).rarity().itemKind(), "switched on");
        // a style file of phase 5 without the block keeps its item kind and brackets from the type line
        StyleDef old = style("""
            { "format": 1, "type_line": { "item_kind": true, "strip_rarity_brackets": false } }
            """);
        assertTrue(old.rarity().itemKind());
        assertTrue(old.rarity().brackets());
        assertTrue(old.rarity().inHeader());
        // a faulty alignment is logged and the block falls back
        List<String> log = new ArrayList<>();
        StyleDef bad = StyleDef.parse("bad.json", JsonParser.parseString("""
            { "format": 1, "rarity": { "align": "top" } }
            """), log::add);
        assertEquals("", bad.rarity().align());
        assertFalse(log.isEmpty());
    }

    @Test
    void statusWithHeader() {
        // Hybrid: with the tier in the head, slot, Two-Handed and the status share one line
        TooltipLine pl = TooltipLine.data(Component.literal("Power Level: 9"), SectionId.TYPE, "dungeon_difficulty", "dungeon_difficulty_power_level",
            Visibility.ALWAYS);
        List<String> head = rows(HybridView.build(model(type(), twoHanded(), pl), builtIn("hybrid"), opt(true, 100), HybridViewTest.FAKE));
        assertTrue(head.get(0).equals("Main Hand · Two-Handed · Power Level: 9"), head.toString());
        // without the head the status stays below as before
        List<String> fb = rows(HybridView.build(model(type(), twoHanded(), pl), builtIn("hybrid"), opt(false, 100), HybridViewTest.FAKE));
        assertEquals("Legendary ★★★★★ · Main Hand · Two-Handed", fb.get(0));
        assertEquals("Power Level: 9", fb.get(1));
    }

    @Test
    void typeAndStatusSplitWhenTooLong() {
        // HALT 1: the Hybrid line breaks between the type part and the status, never inside the status
        TooltipLine pl = TooltipLine.data(Component.literal("Power Level: 9"), SectionId.TYPE, "dungeon_difficulty", "dungeon_difficulty_power_level",
            Visibility.ALWAYS);
        TooltipLine ench = TooltipLine.data(Component.literal("Enchantments: 1/5"), SectionId.TYPE, "modern_enchantments_limiter", "enchantment_limit",
            Visibility.ALWAYS).withOrder(5);
        StyleDef narrow = style("""
            { "format": 1, "layout": { "wrap_width": 240 },
              "type_line": { "item_kind": false, "status_rules": ["dungeon_difficulty_power_level", "enchantment_limit"], "status_with_header": "inline" } }
            """);
        List<String> rows = rows(HybridView.build(model(type(), twoHanded(), pl, ench), narrow, opt(true, 0), HybridViewTest.FAKE));
        assertEquals("Main Hand · Two-Handed", rows.get(0), rows.toString());
        assertEquals("Power Level: 9 · Enchantments: 1/5", rows.get(1), rows.toString());
        // it fits: one line (like the robe)
        List<String> wide = rows(HybridView.build(model(type(), pl), narrow, opt(true, 0), HybridViewTest.FAKE));
        assertEquals("Main Hand · Power Level: 9", wide.get(0), wide.toString());
    }

    @Test
    void slotLineGoesWhenTheTypeLineNamesTheSlot() {
        TooltipLine slot = TooltipLine.data(Component.literal("Slot: Ring"), SectionId.TYPE, "curios", "curios_slot", Visibility.ALWAYS).withOrder(30);
        for (String id : List.of("hybrid", "diablo", "poe")) {
            String all = String.join("|", rows(HybridView.build(model(type(), slot), builtIn(id), opt(true, 100), HybridViewTest.FAKE)));
            assertFalse(all.contains("Slot: Ring"), id + ": " + all);
            // without the slot in the type line the line stays
            TooltipLine noSlot = TooltipLine.data(Component.literal("Legendary"), SectionId.TYPE, "statscope", "data:type", Visibility.ALWAYS)
                .withPayload(new Payload.Type(Component.literal("Legendary"), null, null, Component.literal("Legendary ★★★★★"), null, null, false));
            String kept = String.join("|", rows(HybridView.build(model(noSlot, slot), builtIn(id), opt(true, 100), HybridViewTest.FAKE)));
            assertTrue(kept.contains("Slot: Ring"), id + ": " + kept);
        }
        // the text view as well
        var text = com.drehverschluss.statscope.core.view.TextView.build(model(type(), slot), builtIn("hybrid"),
            new com.drehverschluss.statscope.core.view.TextView.Options(false, false, false, null));
        assertTrue(text.stream().noneMatch(e -> e.left().map(t -> t.getString().contains("Slot: Ring")).orElse(false)));
    }

    @Test
    void relicsResearchLinesGoToTheFooter() {
        MutableComponent bar = Component.literal("");
        for (int i = 0; i < 40; i++) bar.append(Component.literal("|").withStyle(Style.EMPTY.withColor(TextColor.fromRgb(i < 10 ? 0x1800B3 : 0x555555))));
        List<com.mojang.datafixers.util.Either<FormattedText, net.minecraft.world.inventory.tooltip.TooltipComponent>> rest = List.of(
            com.mojang.datafixers.util.Either.left(bar),
            com.mojang.datafixers.util.Either.left(Component.translatable("relics.description.researching.info", "Left Shift")));
        List<String> problems = new ArrayList<>();
        RuleSet rules = TestData.shippedRules(problems);
        List<String> out = new ArrayList<>();
        for (var a : new com.drehverschluss.statscope.core.classify.LineClassifier(rules).classify(rest,
            new com.drehverschluss.statscope.core.classify.LineClassifier.Context("jewelry", java.util.Set.of()))) {
            out.add(a.section().id() + " " + a.ruleId());
        }
        assertEquals(List.of("footer relics_research_bar", "footer control_hint_relics"), out);
    }

    // ------------------------------------------------------------------------------------------------ jewelry

    @Test
    void jewelryHasNoCoreStat() {
        List<String> problems = new ArrayList<>();
        RuleSet rules = TestData.shippedRules(problems);
        assertTrue(problems.isEmpty(), problems.toString());
        assertTrue(rules.coreStats("jewelry").isEmpty());
        assertFalse(rules.coreStats("melee").isEmpty());
        // another pack can switch it on again in its own rule file
        RuleSet.Builder b = new RuleSet.Builder();
        for (String f : TestData.RULE_FILES) b.add(f, TestData.ruleFile(f), problems::add);
        b.add("config/statscope/rules/pack.json", JsonParser.parseString("""
            { "format": 1, "core_stats": { "jewelry": [ { "first_attribute": true } ] } }
            """), problems::add);
        assertTrue(b.build().coreStats("jewelry").get(0).firstAttribute());
    }

    // ------------------------------------------------------------------------------------------------ wrapping

    private static List<String> wrap(String text, int chars) {
        Texts.Parts p = Texts.splitParts(Component.literal(text));
        assertNotNull(p, text);
        List<String> out = new ArrayList<>();
        for (FormattedText t : Texts.wrapParts(p, chars * 6, HybridViewTest.FAKE::width, x -> HybridViewTest.FAKE.wrap(Texts.keepGroups(x), chars * 6))) {
            out.add(Texts.restoreSpaces(t).getString());
        }
        return out;
    }

    @Test
    void wrapsOnlyAtSeparators() {
        // "2031 / 2031 · Pristine" and below "ignores 66% durability damage", never "durability" alone
        List<String> l = wrap("2031 / 2031 · Pristine · ignores 66% durability damage", 32);
        assertEquals(List.of("2031 / 2031 · Pristine", "ignores 66% durability damage"), l);
        // no separator at the end or start of a line
        for (String s : wrap("Power Level: 9 · Enchantments: 1/5 · Two-Handed · Main Hand", 20)) {
            assertFalse(s.endsWith("·") || s.startsWith("·"), s);
        }
        assertEquals(List.of("12.5 base", "+40% Sharpness V"), wrap("12.5 base · +40% Sharpness V", 18));
        // fits: one line
        assertEquals(List.of("a · b"), wrap("a · b", 30));
    }

    @Test
    void firstLineNarrowerThanTheRest() {
        // the Diablo footer: the mod name on the right only takes room on the first line
        Texts.Parts p = Texts.splitParts(Component.literal("Durability: 2031 / 2031 · Pristine · ignores 66% durability damage"));
        List<String> l = new ArrayList<>();
        for (FormattedText t : Texts.wrapParts(p, 24 * 6, 34 * 6, HybridViewTest.FAKE::width,
            (x, w) -> HybridViewTest.FAKE.wrap(Texts.keepGroups(x), w))) l.add(t.getString());
        assertEquals(List.of("Durability: 2031 / 2031", "Pristine", "ignores 66% durability damage"), l);
    }

    @Test
    void partLongerThanTheLineWrapsAtWords() {
        List<String> l = wrap("Pristine · ignores 66% of the durability damage it takes", 20);
        assertEquals("Pristine", l.get(0));
        assertTrue(l.size() >= 3, l.toString());
        for (String s : l.subList(1, l.size())) assertTrue(s.length() <= 20, s);
        assertEquals("ignores 66% of the durability damage it takes", String.join(" ", l.subList(1, l.size())));
    }

    @Test
    void bracketRuleStays() {
        // a separator inside (…) does not split, and a part never breaks inside […]
        assertNull(Texts.splitParts(Component.literal("Speed (00:30 · stacking)")));
        List<String> l = wrap("On hit · gain Speed [⌛ 00:15] [Stacking]", 18);
        assertEquals("On hit", l.get(0));
        for (String s : l) {
            assertEquals(s.chars().filter(c -> c == '[').count(), s.chars().filter(c -> c == ']').count(), "bracket group split: " + s);
        }
    }

    @Test
    void stylesKeptWhenSplitting() {
        TextColor red = TextColor.fromRgb(0xFF0000);
        MutableComponent c = Component.empty().append(Component.literal("Pristine").withStyle(Style.EMPTY.withColor(red)))
            .append(Component.literal(" · ").withStyle(Style.EMPTY.withColor(TextColor.fromRgb(0x888888))))
            .append(Component.literal("ignores 66% durability damage"));
        Texts.Parts p = Texts.splitParts(c);
        assertNotNull(p);
        assertEquals(2, p.parts().size());
        TextColor[] seen = {null};
        p.parts().get(0).visit((st, s) -> {
            if (!s.isEmpty() && seen[0] == null) seen[0] = st.getColor();
            return java.util.Optional.empty();
        }, Style.EMPTY);
        assertEquals(red, seen[0]);
        assertEquals(" · ", p.separator().getString());
    }

    @Test
    void footerWrapsAtSeparatorsInTheView() {
        TooltipLine dur = TooltipLine.data(Component.literal("2031 / 2031"), SectionId.FOOTER, "statscope", "data:durability", Visibility.ALWAYS)
            .withOrder(-10).withPayload(new Payload.Durability(2031, 2031));
        TooltipLine state = TooltipLine.data(Component.literal("Pristine"), SectionId.FOOTER, "afterwear", "afterwear_integrity", Visibility.ALWAYS);
        TooltipLine bonus = TooltipLine.data(Component.literal("ignores 66% durability damage"), SectionId.FOOTER, "apotheosis", "apotheosis_durability",
            Visibility.ALWAYS).withOrder(5);
        StyleDef diablo = builtIn("diablo");
        // the wrap width of the style is the limit; make the tooltip narrow
        StyleDef narrow = style("""
            { "format": 1, "layout": { "wrap_width": 200 },
              "footer": { "join_rules": ["data:durability", "afterwear_integrity", "apotheosis_durability"], "durability_bar": false } }
            """);
        List<String> rows = rows(HybridView.build(model(dur, state, bonus), narrow, opt(false, 0), HybridViewTest.FAKE));
        String joined = String.join("\n", rows);
        assertFalse(joined.contains("·\n") || joined.contains("\n·"), joined);
        assertNotNull(diablo);
        assertTrue(rows.contains("2031 / 2031 · Pristine") && rows.contains("ignores 66% durability damage"), joined);
    }
}
