package com.drehverschluss.statscope.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.drehverschluss.statscope.core.compare.CompareRules.Polarity;
import com.drehverschluss.statscope.core.compare.CompareResult;
import com.drehverschluss.statscope.core.compare.CompareView;
import com.drehverschluss.statscope.core.compare.Comparison;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.view.SchoolFold;
import com.drehverschluss.statscope.core.view.TextView;
import com.drehverschluss.statscope.core.view.hybrid.HybridElement;
import com.drehverschluss.statscope.core.view.hybrid.HybridView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;

/** Phase 10 (0.1.3, concept 16.2): equal spell schools of the base values and the affix group in one line. */
class Phase10Test {
    private static final String[] STYLES = {"hybrid", "diablo", "poe", "vanilla_plus"};
    /** Spell Power's registry order, then More RPG Library (checked in the jars: a LinkedHashMap). */
    private static final List<String> REGISTRY = List.of("arcane", "fire", "frost", "healing", "lightning", "soul", "water", "air", "earth", "nature");
    private static final int AFFIX = 0x5555FF, IMPROVED = 0x55FFFF, BASE = 0x5555FF;
    private static final String MT = "add_multiplied_total", MB = "add_multiplied_base";
    /** The eight schools of the Warlord gem in the order of the affix group (by attribute id) and the school line. */
    private static final String SCHOOL_LINE = "Arcane · Fire · Frost · Lightning · Soul · Water · Air · Earth";

    private static StyleDef builtIn(String id) {
        return StyleDef.parse(id + ".json", TestData.json("/assets/statscope/statscope/styles/" + id + ".json"), s -> {});
    }

    private static String cap(String s) {
        return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    /** A spell school line like {@code AttributeReader} builds it (0.1.3: with the fold data). */
    private static TooltipLine school(String rule, String value, String school, String op, int order) {
        return school(rule, value, school, op, order, rule.equals("data:base") ? BASE : AFFIX, false);
    }

    private static TooltipLine school(String rule, String value, String school, String op, int order, int color, boolean star) {
        boolean healing = school.equals("healing");
        String name = healing ? "Healing Power" : cap(school) + " Spell Power";
        Style st = Style.EMPTY.withColor(TextColor.fromRgb(color));
        Component text = Component.literal(value + " " + name).withStyle(st);
        Payload.Stat s = new Payload.Stat(-1, Component.literal(value).withStyle(st), Component.literal(name).withStyle(st), text, star)
            .withSchool(Component.literal(healing ? name : cap(school)).withStyle(st), healing ? null : Component.literal("Spell Power").withStyle(st))
            .withFold(new Payload.Fold(op, REGISTRY.indexOf(school), -1));
        String attr = "spell_power:" + school + "|" + op;
        String key = switch (rule) {
            case "data:gem_stat" -> "gem_stat:" + attr;
            case "data:affix_stat" -> "affix_stat:apotheosis:armor/attribute/" + school + "|" + attr;
            default -> "total:" + attr;
        };
        SectionId section = rule.equals("data:base") ? SectionId.BASE : SectionId.AFFIXES;
        return TooltipLine.data(withBullet(rule, text), section, "statscope", rule, Visibility.ALWAYS).withOrder(order).withPayload(s)
            .withIdent(new TooltipLine.Ident(key, rule.equals("data:base") ? null : "stat:" + attr, text));
    }

    /** The line text of the text view: bullet of the Hybrid style in front, as {@code AttributeReader.iconLine} writes it. */
    private static Component withBullet(String rule, Component text) {
        String b = rule.equals("data:gem_stat") ? "◇ " : rule.equals("data:affix_stat") ? "◆ " : "";
        return Component.literal(b).append(text);
    }

    /** Any other attribute line (Attack Damage of the Warlord gem). */
    private static TooltipLine other(String rule, String value, String name, int order) {
        Style st = Style.EMPTY.withColor(TextColor.fromRgb(AFFIX));
        Component text = Component.literal(value + " " + name).withStyle(st);
        SectionId section = rule.equals("data:base") ? SectionId.BASE : SectionId.AFFIXES;
        return TooltipLine.data(withBullet(rule, text), section, "statscope", rule, Visibility.ALWAYS).withOrder(order)
            .withPayload(new Payload.Stat(-1, Component.literal(value).withStyle(st), Component.literal(name).withStyle(st), text, false))
            .withIdent(new TooltipLine.Ident("gem_stat:minecraft:generic.attack_damage|" + MT, "stat:minecraft:generic.attack_damage|" + MT, text));
    }

    /** Oxygenated Blight Hat with the Chipped Gem of the Warlord: Attack Damage and 9 schools, all "+9.74%" (no Nature). */
    private static List<TooltipLine> warlord(String value) {
        List<TooltipLine> l = new ArrayList<>();
        l.add(other("data:gem_stat", value, "Attack Damage", 0));
        // the affix group sorts by attribute id: Air, Arcane, Earth, Fire, Frost, Healing, Lightning, Soul, Water
        String[] byId = {"air", "arcane", "earth", "fire", "frost", "healing", "lightning", "soul", "water"};
        for (int i = 0; i < byId.length; i++) l.add(school("data:gem_stat", value, byId[i], MT, i + 1));
        return l;
    }

    private static TooltipModel model(List<TooltipLine> lines) {
        return new TooltipModel("armor", List.copyOf(lines), false, true);
    }

    private static HybridView.Options opt(boolean ctrl, int width) {
        return new HybridView.Options(false, ctrl, null, width, 2);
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

    private static List<HybridElement.Row> rowElements(HybridView.Result r) {
        List<HybridElement.Row> out = new ArrayList<>();
        for (var e : r.elements()) if (e.right().orElse(null) instanceof HybridElement.Row row) out.add(row);
        return out;
    }

    private static List<String> build(String style, List<TooltipLine> lines, boolean ctrl) {
        return rows(HybridView.build(model(lines), builtIn(style), opt(ctrl, 600), HybridViewTest.FAKE));
    }

    // ------------------------------------------------------------------------------------------------ folding

    @Test
    void warlordGemFoldsIntoThreeLines() {
        List<String> r = build("hybrid", warlord("+9.74%"), false);
        assertEquals(List.of("◇ +9.74% Attack Damage", "◇ +9.74% Spell Power", SCHOOL_LINE, "◇ +9.74% Healing Power"), r);
        // the second row is small and starts where the text of the first row starts (bullet + icon column)
        List<HybridElement.Row> rows = rowElements(HybridView.build(model(warlord("+9.74%")), builtIn("hybrid"), new HybridView.Options(false, false, null, 600, 4),
            HybridViewTest.FAKE));
        HybridElement.Row head = rows.get(1), list = rows.get(2);
        int textStart = 0;
        for (HybridElement.Cell c : head.cells()) {
            if (c.text() != null && c.text().getString().contains("Spell Power")) break;
            textStart += c.width();
        }
        assertEquals(textStart, list.cells().get(0).width(), "indent of the school line");
        assertTrue(list.cells().get(1).scale() < 1F, "school line small at GUI 4");
    }

    @Test
    void warlordInEveryStyle() {
        for (String id : STYLES) {
            String all = String.join("\n", build(id, warlord("+9.74%"), false));
            assertTrue(all.contains("+9.74% Spell Power"), id + ": " + all);
            assertTrue(all.contains(SCHOOL_LINE), id + ": " + all);
            assertTrue(all.contains("+9.74% Healing Power"), id + ": " + all);
            assertTrue(all.contains("+9.74% Attack Damage"), id + ": " + all);
            assertFalse(all.contains("Fire Spell Power"), id + ": " + all);
        }
        // bullets of the styles: Diablo ◈, Path of Exile and Vanilla+ none for gem lines
        assertTrue(build("diablo", warlord("+9.74%"), false).contains("◈ +9.74% Spell Power"));
        assertTrue(build("poe", warlord("+9.74%"), false).contains("+9.74% Spell Power"));
        assertTrue(build("vanilla_plus", warlord("+9.74%"), false).contains("+9.74% Spell Power"));
    }

    @Test
    void unequalValuesSplitTheGroup() {
        List<TooltipLine> l = List.of(school("data:affix_stat", "+10%", "arcane", MB, 0), school("data:affix_stat", "+5%", "fire", MB, 1),
            school("data:affix_stat", "+10%", "frost", MB, 2), school("data:affix_stat", "+7%", "lightning", MB, 3),
            school("data:affix_stat", "+5%", "soul", MB, 4));
        assertEquals(List.of("◆ +10% Spell Power", "Arcane · Frost", "◆ +5% Spell Power", "Fire · Soul", "◆ +7% Lightning Spell Power"),
            build("hybrid", l, false));
    }

    @Test
    void equalMeansTheShownRoundedNumber() {
        // "+9.74%" from 0.0974 and from 0.09741 show the same; "+9.7%" does not
        List<TooltipLine> l = List.of(school("data:gem_stat", "+9.74%", "arcane", MT, 0), school("data:gem_stat", "+9.74%", "fire", MT, 1),
            school("data:gem_stat", "+9.7%", "frost", MT, 2));
        assertEquals(List.of("◇ +9.74% Spell Power", "Arcane · Fire", "◇ +9.7% Frost Spell Power"), build("hybrid", l, false));
    }

    @Test
    void baseAffixAndGemNeverMix() {
        List<TooltipLine> l = List.of(school("data:base", "+5%", "arcane", MB, 0), school("data:base", "+5%", "fire", MB, 1),
            school("data:affix_stat", "+5%", "frost", MB, 2), school("data:gem_stat", "+5%", "soul", MB, 3),
            school("data:affix_stat", "+5%", "lightning", MB, 4));
        List<String> r = build("hybrid", l, false);
        // the base values fold among themselves (a robe), the affix lines among themselves, the gem line stays alone
        assertTrue(r.contains("+5% Spell Power"), r.toString());
        assertTrue(r.contains("Arcane · Fire"), r.toString());
        assertTrue(r.contains("◆ +5% Spell Power"), r.toString());
        assertTrue(r.contains("Frost · Lightning"), r.toString());
        assertTrue(r.contains("◇ +5% Soul Spell Power"), r.toString());
        // the plan itself: one key per kind of line
        SchoolFold.Plan p = SchoolFold.plan(List.of(school("data:affix_stat", "+5%", "frost", MB, 0), school("data:gem_stat", "+5%", "soul", MB, 1)), x -> true);
        assertTrue(p.isEmpty());
    }

    @Test
    void operationsNeverMix() {
        // Hat: "+24.36% Soul Spell Power" (add_multiplied_base) and "◇ +24.36% Fire …" (add_multiplied_total) stay apart
        List<TooltipLine> l = List.of(school("data:gem_stat", "+10%", "arcane", MB, 0), school("data:gem_stat", "+10%", "fire", MT, 1),
            school("data:gem_stat", "+3", "frost", "add_value", 2), school("data:gem_stat", "+3", "soul", "add_value", 3));
        assertEquals(List.of("◇ +10% Arcane Spell Power", "◇ +10% Fire Spell Power", "◇ +3 Spell Power", "Frost · Soul"), build("hybrid", l, false));
    }

    @Test
    void colorAndStarOfTheNumberCount() {
        // base values: "improved" (an affix or gem adds to it) never folds with a plain one, a star never with no star
        List<TooltipLine> l = List.of(school("data:base", "+5%", "arcane", MB, 0, IMPROVED, false), school("data:base", "+5%", "fire", MB, 1, BASE, false),
            school("data:affix_stat", "+8%", "frost", MB, 2, AFFIX, true), school("data:affix_stat", "+8%", "soul", MB, 3, AFFIX, false));
        List<String> r = build("hybrid", l, false);
        assertEquals(List.of("+5% Arcane Spell Power", "+5% Fire Spell Power", "◆ +8% Frost Spell Power ★", "◆ +8% Soul Spell Power"), r);
        // the same star on both folds, the star behind the first row
        List<TooltipLine> s = List.of(school("data:affix_stat", "+8%", "frost", MB, 0, AFFIX, true), school("data:affix_stat", "+8%", "soul", MB, 1, AFFIX, true));
        assertEquals(List.of("◆ +8% Spell Power ★", "Frost · Soul"), build("hybrid", s, false));
    }

    @Test
    void oneSchoolAloneAndHealingStayNormalLines() {
        List<TooltipLine> l = List.of(school("data:gem_stat", "+9.74%", "fire", MT, 0), school("data:gem_stat", "+9.74%", "healing", MT, 1));
        assertEquals(List.of("◇ +9.74% Fire Spell Power", "◇ +9.74% Healing Power"), build("hybrid", l, false));
        assertTrue(SchoolFold.plan(l, x -> true).isEmpty());
    }

    @Test
    void sameSchoolTwiceDoesNotFoldWithItself() {
        List<TooltipLine> l = List.of(school("data:base", "+5%", "fire", MB, 0), school("data:base", "+5%", "fire", MB, 1));
        assertTrue(SchoolFold.plan(l, x -> true).isEmpty());
    }

    // ------------------------------------------------------------------------------------------------ keys and comparison

    @Test
    void infoKeyShowsEverySchool() {
        String all = String.join("\n", build("hybrid", warlord("+9.74%"), true));
        assertFalse(all.contains("+9.74% Spell Power"), all);
        for (String s : List.of("Air", "Arcane", "Earth", "Fire", "Frost", "Lightning", "Soul", "Water")) {
            assertTrue(all.contains("◇ +9.74% " + s + " Spell Power"), s + ": " + all);
        }
    }

    @Test
    void comparisonResolvesTheGroupWithOneMarkerEach() {
        List<TooltipLine> hovered = warlord("+9.74%");
        List<TooltipLine> equipped = warlord("+5%");
        CompareResult res = Comparison.compare(model(hovered), model(equipped), true, a -> Polarity.HIGHER);
        for (CompareView.Mode mode : List.of(CompareView.Mode.INLINE, CompareView.Mode.COMPACT, CompareView.Mode.SIDE_BY_SIDE)) {
            CompareView cv = new CompareView(mode, res, Component.literal("Blight Hat"), true, List.of());
            List<String> r = rows(HybridView.build(model(hovered), builtIn("hybrid"), new HybridView.Options(false, false, null, 600, 2, cv), HybridViewTest.FAKE));
            String all = String.join("\n", r);
            assertFalse(all.contains("+9.74% Spell Power"), mode + ": " + all);
            for (String s : List.of("Air", "Arcane", "Earth", "Fire", "Frost", "Lightning", "Soul", "Water")) {
                String line = r.stream().filter(x -> x.startsWith("◇ +9.74% " + s + " Spell Power")).findFirst().orElse(null);
                assertNotNull(line, mode + " " + s + ": " + all);
                // inline: every school its own arrow; compact: markers only in the core stats
                if (mode != CompareView.Mode.COMPACT) assertTrue(line.contains("|"), mode + " " + s + ": " + line);
            }
        }
        // the idents of the data lines are the same as in 0.1.2: one mark per school
        assertNotNull(res.marks().get("gem_stat:spell_power:fire|" + MT));
        assertNotNull(res.marks().get("gem_stat:spell_power:air|" + MT));
    }

    @Test
    void itemWithoutSchoolsIsUnchanged() {
        List<TooltipLine> l = List.of(other("data:gem_stat", "+9.74%", "Attack Damage", 0), other("data:gem_stat", "+3%", "Armor Toughness", 1));
        assertTrue(SchoolFold.plan(l, x -> true).isEmpty());
        assertEquals(List.of("◇ +9.74% Attack Damage", "◇ +3% Armor Toughness"), build("hybrid", l, false));
    }

    @Test
    void schoolLineBreaksOnlyAtSeparatorsWithItsIndent() {
        // narrow tooltip: the list wraps at " · ", every continuation row keeps the indent of the first
        List<HybridElement.Row> rows = rowElements(HybridView.build(model(warlord("+9.74%")), builtIn("hybrid"), opt(false, 0), HybridViewTest.FAKE));
        List<String> r = rows(HybridView.build(model(warlord("+9.74%")), builtIn("hybrid"), opt(false, 0), HybridViewTest.FAKE));
        int head = r.indexOf("◇ +9.74% Spell Power"), healing = r.indexOf("◇ +9.74% Healing Power");
        assertTrue(healing - head > 2, "the school line wraps: " + r);
        StringBuilder joined = new StringBuilder();
        for (int i = head + 1; i < healing; i++) {
            String part = r.get(i);
            assertFalse(part.startsWith("·") || part.endsWith("·"), part);
            joined.append(i > head + 1 ? " · " : "").append(part);
            assertEquals(rows.get(head + 1).cells().get(0).width(), rows.get(i).cells().get(0).width(), "indent of row " + i);
        }
        assertEquals(SCHOOL_LINE, joined.toString());
    }

    @Test
    void textViewFoldsPlain() {
        List<String> out = new ArrayList<>();
        for (var e : TextView.build(model(warlord("+9.74%")), builtIn("hybrid").withView(StyleDef.VIEW_TEXT), new TextView.Options(false, false, false, null))) {
            e.left().ifPresent(t -> out.add(t.getString()));
        }
        int i = out.indexOf("◇ +9.74% Spell Power");
        assertTrue(i >= 0, out.toString());
        assertEquals("   " + SCHOOL_LINE, out.get(i + 1));
        assertTrue(out.contains("◇ +9.74% Healing Power"), out.toString());
        // with the info key every school on its own
        List<String> ctrl = new ArrayList<>();
        for (var e : TextView.build(model(warlord("+9.74%")), builtIn("hybrid").withView(StyleDef.VIEW_TEXT), new TextView.Options(false, true, false, null))) {
            e.left().ifPresent(t -> ctrl.add(t.getString()));
        }
        assertFalse(ctrl.contains("◇ +9.74% Spell Power"), ctrl.toString());
        assertTrue(ctrl.contains("◇ +9.74% Fire Spell Power"), ctrl.toString());
    }
}
