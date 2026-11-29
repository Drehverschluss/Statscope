package com.drehverschluss.statscope.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.drehverschluss.statscope.core.model.AttributeEntry;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.StatLines;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.view.DebugInfo;
import com.drehverschluss.statscope.core.view.TextView;
import com.drehverschluss.statscope.core.view.hybrid.HybridElement;
import com.drehverschluss.statscope.core.view.hybrid.HybridView;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.junit.jupiter.api.Test;

/** Phase 6: attribute descriptions, the fixed order of the stat affixes and the new rules. */
class Phase6Test {
    private static final String[] BUILT_IN = {"hybrid", "diablo", "poe", "vanilla_plus"};
    private static final String ARMOR = "attribute.name.generic.armor";

    private static StyleDef builtIn(String id) {
        return StyleDef.parse(id + ".json", TestData.json("/assets/statscope/statscope/styles/" + id + ".json"), s -> {});
    }

    // ------------------------------------------------------------------------------------------------ descriptions

    @Test
    void descriptionOncePerAttributeAndOnlyWithATranslatedKey() {
        Set<String> translated = Set.of(ARMOR + ".desc", "attribute.name.generic.attack_damage.desc");
        StatLines.Descriptions d = new StatLines.Descriptions(true, translated::contains);
        assertEquals(ARMOR + ".desc", d.take(ARMOR));
        assertNull(d.take(ARMOR), "the second line of the same attribute gets none");
        assertNull(d.take("attribute.name.generic.luck"), "no translated key, no line");
        assertEquals("attribute.name.generic.attack_damage.desc", d.take("attribute.name.generic.attack_damage"));
        StatLines.Descriptions off = new StatLines.Descriptions(false, translated::contains);
        assertNull(off.take(ARMOR), "switched off in the style");
    }

    @Test
    void styleSwitchIsOnByDefaultAndInAllBuiltInStyles() {
        for (String id : BUILT_IN) assertTrue(builtIn(id).attributeDescriptions(), id);
        assertTrue(StyleDef.parse("t.json", JsonParser.parseString("{ \"format\": 1 }"), s -> {}).attributeDescriptions());
        List<String> log = new ArrayList<>();
        assertFalse(StyleDef.parse("t.json", JsonParser.parseString("{ \"format\": 1, \"attribute_descriptions\": false }"), log::add).attributeDescriptions());
        assertTrue(log.isEmpty(), log.toString());
    }

    @Test
    void descriptionStandsSmallUnderItsLineOnlyWithTheInfoKey() {
        AttributeEntry armor = entry("minecraft:generic.armor");
        TooltipLine core = stat(SectionId.CORE, "8", "Armor", armor);
        TooltipLine desc = description(SectionId.CORE, armor, "Reduces damage taken");
        TooltipLine base = stat(SectionId.BASE, "+2", "Max Health", entry("minecraft:generic.max_health"));
        TooltipModel m = new TooltipModel("armor", List.of(core, desc, base), false, true);
        for (String id : BUILT_IN) {
            List<String> plain = rows(HybridView.build(m, builtIn(id), opt(false, null), HybridViewTest.FAKE));
            assertEquals(-1, indexOf(plain, "Reduces damage taken"), id + ": " + plain);
            List<HybridElement> els = elements(HybridView.build(m, builtIn(id), opt(true, null), HybridViewTest.FAKE));
            List<String> ctrl = rows(els);
            int v = indexOf(ctrl, "8"), d = indexOf(ctrl, "Reduces damage taken"), b = indexOf(ctrl, "Max Health");
            assertTrue(v >= 0 && d == v + 1 && b > d, id + ": " + ctrl);
            HybridElement.Row row = (HybridElement.Row) els.get(d);
            assertTrue(row.cells().stream().anyMatch(c -> c.text() != null && c.scale() < 1F), id + ": small line");
        }
        // text view: only with the info key as well
        List<String> text = texts(TextView.build(m, builtIn("hybrid").withView(StyleDef.VIEW_TEXT), new TextView.Options(false, true, false, null, null, null)));
        assertTrue(String.join("\n", text).contains("Reduces damage taken"), text.toString());
    }

    @Test
    void debugKeyNamesTheDescriptionKey() {
        AttributeEntry armor = entry("minecraft:generic.armor");
        TooltipModel m = new TooltipModel("armor", List.of(stat(SectionId.CORE, "8", "Armor", armor), description(SectionId.CORE, armor, "Reduces damage")),
            false, true);
        DebugInfo info = new DebugInfo() {
            @Override
            public String fileOf(String ruleId) {
                return null;
            }

            @Override
            public String replacedBy(String ruleId) {
                return null;
            }
        };
        String all = String.join(" ", rows(HybridView.build(m, builtIn("hybrid"), opt(true, info), HybridViewTest.FAKE)));
        assertTrue(all.contains("data:attribute_description") && all.contains("key " + ARMOR + ".desc"), all);
    }

    // ------------------------------------------------------------------------------------------------ stat affix order

    @Test
    void statAffixesFollowTheCoreStatsThenTheAttributeId() {
        List<String> core = List.of("minecraft:generic.attack_damage", "minecraft:generic.attack_speed", "statscope:attack_range");
        List<StatLines.AffixGroup> in = List.of(
            group("minecraft:generic.luck", 0, "apotheosis:sword/attribute/lucky"),
            group("statscope:attack_range", 0, "apotheosis:sword/attribute/lengthy"),
            group("minecraft:generic.attack_speed", 2, "apotheosis:sword/attribute/graceful"),
            group("apothic_attributes:life_steal", 0, "apotheosis:sword/attribute/vampiric"),
            group("minecraft:generic.attack_damage", 0, "apotheosis:sword/attribute/violent"),
            group("minecraft:generic.attack_damage", 0, "apotheosis:sword/attribute/elusive"),
            group("minecraft:generic.armor", 0, "apotheosis:sword/attribute/fortified"));
        List<String> expected = List.of("elusive", "violent", "graceful", "lengthy", "vampiric", "fortified", "lucky");
        assertEquals(expected, names(StatLines.sortAffixes(in, core)));
        // any input order gives the same result (it changed from game start to game start)
        List<StatLines.AffixGroup> reversed = new ArrayList<>(in);
        java.util.Collections.reverse(reversed);
        assertEquals(expected, names(StatLines.sortAffixes(reversed, core)));
        java.util.Collections.shuffle(reversed, new java.util.Random(6));
        assertEquals(expected, names(StatLines.sortAffixes(reversed, core)));
        // without core stats: only by attribute id
        assertEquals(List.of("vampiric", "fortified", "elusive", "violent", "graceful", "lucky", "lengthy"), names(StatLines.sortAffixes(in, List.of())));
    }

    @Test
    void infoLinesStayWithTheirAffix() {
        TooltipLine info = TooltipLine.data(Component.literal("   [5 - 10]"), SectionId.AFFIXES, "statscope", "data:affix_stat_info", Visibility.CTRL);
        StatLines.AffixGroup a = new StatLines.AffixGroup("minecraft:generic.luck", 0, "x:lucky", "attribute.name.generic.luck",
            List.of(affixLine("+1 Luck"), info));
        StatLines.AffixGroup b = new StatLines.AffixGroup("minecraft:generic.armor", 0, "x:fortified", "attribute.name.generic.armor", List.of(affixLine("+2 Armor")));
        List<StatLines.AffixGroup> out = StatLines.sortAffixes(List.of(a, b), List.of());
        assertEquals("+2 Armor", out.get(0).lines().get(0).plain());
        assertEquals(List.of("+1 Luck", "   [5 - 10]"), out.get(1).lines().stream().map(TooltipLine::plain).toList());
    }

    // ------------------------------------------------------------------------------------------------ rules (HALT 1)

    private static List<String> classify(List<Either<FormattedText, TooltipComponent>> rest, Set<String> data) {
        List<String> problems = new ArrayList<>();
        com.drehverschluss.statscope.core.rules.RuleSet rules = TestData.shippedRules(problems);
        assertTrue(problems.stream().noneMatch(p -> p.contains("skipped")), problems.toString());
        List<String> out = new ArrayList<>();
        for (var a : new com.drehverschluss.statscope.core.classify.LineClassifier(rules).classify(rest,
            new com.drehverschluss.statscope.core.classify.LineClassifier.Context("melee", data))) {
            out.add(a.section().id() + " " + a.ruleId() + (a.drop() != null ? " " + a.drop() : ""));
        }
        return out;
    }

    @Test
    void icebergTitleBreakStaysInvisibleInTheTypeSection() {
        List<String> out = classify(List.of(Either.right(new com.anthonyhilyard.iceberg.component.TitleBreakComponent())), Set.of());
        assertEquals(List.of("type iceberg_title_break"), out);
    }

    @Test
    void aStyleRuleEndsAnOpenBlock() {
        // Spell Engine's tooltip block takes the literal details, but not the blue italic mod name behind them (K1)
        List<Either<FormattedText, TooltipComponent>> rest = List.of(
            Either.left(Component.translatable("spell.tooltip.hold_for_details")),
            Either.left(Component.literal("Deals 5 damage")),
            Either.left(Component.literal("Simply Swords").withStyle(net.minecraft.ChatFormatting.BLUE, net.minecraft.ChatFormatting.ITALIC)));
        List<String> out = classify(rest, Set.of("spell_engine:spells"));
        assertEquals("spells spell_engine_tooltip/block REPLACED", out.get(1));
        assertEquals("footer mod_name", out.get(2), out.toString());
    }

    @Test
    void newRulesOfOtherMods() {
        List<Either<FormattedText, TooltipComponent>> rest = List.of(
            Either.left(Component.translatable("misc.silentgear.tooltip.properties", "[Left Control]")),
            Either.left(Component.translatable("item_desc.holdshift")),
            Either.left(Component.translatable("armorEffect.explosionResistance", "20%")),
            Either.left(Component.translatable("immersive_armors.incomplete", 0, 4)),
            Either.left(Component.translatable("item.remnant_bosses.warden.set.two")),
            Either.left(Component.translatable("tooltip.armor.crystalite_set")),
            Either.left(Component.translatable("loot_n_explore.relic.bonuses")));
        assertEquals(List.of("footer control_hint_silentgear", "footer control_hint_create_sa", "effects immersive_armors_effect",
            "set_bonus immersive_armors_set", "set_bonus remnant_bosses_set", "set_bonus betterend_set", "base loot_n_explore_relic_heading"),
            classify(rest, Set.of()));
    }

    @Test
    void aMarkerStaysWithItsValue() {
        Component g = com.drehverschluss.statscope.core.text.Texts.glued(Component.literal("▲ 0.3"));
        assertFalse(g.getString().contains(" "), "no normal space to wrap at: " + g.getString());
        assertEquals(" ▲ 0.3", com.drehverschluss.statscope.core.text.Texts.restoreSpaces(g).getString());
        // in a line that does not wrap the protected spaces are normal ones again
        StyleDef s = builtIn("hybrid");
        TooltipLine dur = TooltipLine.data(Component.empty().append(Component.literal("2031 / 2031")).append(g), SectionId.OTHER, "statscope", "test", Visibility.ALWAYS);
        String all = String.join(" | ", rows(HybridView.build(new TooltipModel("melee", List.of(dur), false, true), s, opt(false, null), HybridViewTest.FAKE)));
        assertTrue(all.contains("2031 / 2031 ▲ 0.3"), all);
    }

    @Test
    void emptyHeadingBecomesANormalLine() {
        StyleDef s = builtIn("vanilla_plus");
        TooltipLine limit = TooltipLine.data(Component.translatable("modern_enchantments_limiter.tooltip.enchantment_limit", 0, 6), SectionId.TYPE,
            "modern_enchantments_limiter", "enchantment_limit", Visibility.ALWAYS);
        TooltipModel m = new TooltipModel("melee", List.of(stat(SectionId.CORE, "6", "Attack Damage", entry("minecraft:generic.attack_damage")), limit),
            false, true);
        List<HybridElement> els = elements(HybridView.build(m, s, opt(false, null), HybridViewTest.FAKE));
        int i = indexOf(rows(els), "statscope.heading.enchantment_slots");
        assertTrue(i >= 0, rows(els).toString());
        HybridElement.Cell cell = ((HybridElement.Row) els.get(i)).cells().get(0);
        assertEquals(s.hybridColors().status(), ((Component) cell.text()).getStyle().getColor(), "a normal line, not the heading color");
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static List<String> names(List<StatLines.AffixGroup> groups) {
        return groups.stream().map(g -> g.affix().substring(g.affix().lastIndexOf('/') + 1)).toList();
    }

    private static StatLines.AffixGroup group(String attr, int op, String affix) {
        return new StatLines.AffixGroup(attr, op, affix, "k", List.of(affixLine(affix)));
    }

    private static TooltipLine affixLine(String text) {
        return TooltipLine.data(Component.literal(text), SectionId.AFFIXES, "statscope", "data:affix_stat", Visibility.ALWAYS);
    }

    private static AttributeEntry entry(String attr) {
        return new AttributeEntry(ResourceLocation.parse(attr), "chest", null, 8, List.of(), false, false);
    }

    private static TooltipLine description(SectionId section, AttributeEntry entry, String text) {
        Component body = Component.literal(text);
        return TooltipLine.data(Component.literal("   ").append(body), section, "statscope", "data:attribute_description", Visibility.CTRL)
            .withPayload(new Payload.Description(body, ARMOR + ".desc")).withAttribute(entry);
    }

    private static TooltipLine stat(SectionId section, String value, String name, AttributeEntry entry) {
        Component text = Component.literal(value + " " + name);
        return TooltipLine.data(text, section, "statscope", section == SectionId.CORE ? "data:core" : "data:base", Visibility.ALWAYS)
            .withPayload(new Payload.Stat(-1, Component.literal(value), Component.literal(name), text, false)).withAttribute(entry);
    }

    private static HybridView.Options opt(boolean ctrl, DebugInfo debug) {
        return new HybridView.Options(false, ctrl, null, 0, 4, null, debug); // GUI 4: small lines stay 0.75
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
            if (e instanceof HybridElement.Row row) {
                StringBuilder sb = new StringBuilder();
                for (HybridElement.Cell c : row.cells()) if (c.text() != null) sb.append(c.text().getString());
                out.add(sb.toString());
            } else out.add(e instanceof HybridElement.Separator ? "──" : "");
        }
        return out;
    }

    private static List<String> texts(List<Either<FormattedText, TooltipComponent>> els) {
        List<String> out = new ArrayList<>();
        for (Either<FormattedText, TooltipComponent> e : els) out.add(e.map(FormattedText::getString, c -> "<" + c.getClass().getSimpleName() + ">"));
        return out;
    }

    private static int indexOf(List<String> rows, String part) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).contains(part)) return i;
        return -1;
    }
}
