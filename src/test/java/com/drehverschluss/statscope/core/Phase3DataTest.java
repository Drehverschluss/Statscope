package com.drehverschluss.statscope.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.text.ItemKind;
import com.drehverschluss.statscope.core.text.Texts;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

/** Phase 3: new style fields, item kind, value ranges from the component tree, small text helpers. */
class Phase3DataTest {

    @Test
    void shippedHybridStyleHasTheNewFields() {
        List<String> problems = new ArrayList<>();
        StyleDef s = StyleDef.parse("hybrid.json", TestData.json("/assets/statscope/statscope/styles/hybrid.json"), problems::add);
        assertTrue(problems.isEmpty(), problems.toString());
        assertTrue(s.hybrid());
        assertEquals(7, s.groups().size());
        assertEquals(List.of(SectionId.TYPE, SectionId.CORE), s.groups().get(0));
        assertEquals(s.groupOf(SectionId.AFFIXES), s.groupOf(SectionId.EFFECTS));
        assertEquals(240, s.layout().wrapWidth());
        assertEquals(1.5F, s.coreStats().scale(), 0.001F);
        assertTrue(s.coreStats().icons());
        assertTrue(s.typeLine().stripRarityBrackets());
        assertEquals(StyleDef.Sockets.COMPACT, s.sockets().display());
        assertEquals("ornament", s.separators().betweenGroups());
        assertEquals(TextColor.fromRgb(0x9FD0FF), s.hybridColors().resistance());
        assertEquals("⛨ ", s.bullets().resistance());
        assertEquals(TextColor.fromRgb(0x6CC35F), s.footer().barColors().pristine());
        assertTrue(s.footer().joinRules().contains("afterwear_integrity"));
    }

    @Test
    void phase2StyleFileStaysValid() {
        // a file without any of the new fields: no problems, defaults for everything new
        List<String> problems = new ArrayList<>();
        StyleDef s = StyleDef.parse("old.json", JsonParser.parseString("""
            { "format": 1, "name": "Old", "sections": [ { "id": "type", "align": "center" } ],
              "colors": { "improved": "#8888FF" }, "footer": { "key_hint": true, "control_hints": true } }
            """), problems::add);
        assertTrue(problems.isEmpty(), problems.toString());
        assertEquals(StyleDef.VIEW_HYBRID, s.view());
        assertEquals(StyleDef.Layout.DEFAULT, s.layout());
        assertEquals(StyleDef.DEFAULT_GROUPS, s.groups());
        assertEquals(StyleDef.HybridColors.DEFAULT, s.hybridColors());
        assertEquals(StyleDef.Footer.DEFAULT.barColors(), s.footer().barColors());
    }

    @Test
    void faultyNewFieldsFallBack() {
        List<String> problems = new ArrayList<>();
        StyleDef s = StyleDef.parse("bad.json", JsonParser.parseString("""
            { "format": 1, "view": "fancy",
              "layout": { "wrap_width": 5 },
              "groups": [ ["type", "attic"], "core", [] ],
              "core_stats": { "scale": 9 },
              "colors": { "resistance": "nope" },
              "type_line": { "strip_rarity_brackets": "yes" } }
            """), problems::add);
        assertEquals(StyleDef.VIEW_HYBRID, s.view());
        assertEquals(StyleDef.Layout.DEFAULT, s.layout());
        assertEquals(List.of(List.of(SectionId.TYPE)), s.groups(), "unknown ids and broken groups are skipped");
        assertEquals(StyleDef.CoreStats.DEFAULT, s.coreStats());
        assertEquals(StyleDef.HybridColors.DEFAULT, s.hybridColors());
        assertEquals(StyleDef.TypeLine.DEFAULT, s.typeLine());
        assertEquals(7, problems.size(), problems.toString());
        // unlisted sections get their own group behind the listed ones
        assertTrue(s.groupOf(SectionId.CORE) != s.groupOf(SectionId.BASE));
    }

    @Test
    void pixelSnapKeepsScaledTextOnWholePixels() {
        StyleDef.Layout l = StyleDef.Layout.DEFAULT;
        assertEquals(1F, l.snap(0.75F, 2), 0.0001F, "GUI 2: 1.5 px per font pixel → 2 px");
        assertEquals(2F / 3F, l.snap(0.75F, 3), 0.0001F, "GUI 3: 2.25 → 2 px");
        assertEquals(0.75F, l.snap(0.75F, 4), 0.0001F, "GUI 4: exactly 3 px");
        assertEquals(1F, l.snap(0.75F, 1), 0.0001F, "at least one pixel");
        assertEquals(5F / 3F, l.snap(1.5F, 3), 0.0001F, "big core value at GUI 3");
        assertEquals(1.5F, l.snap(1.5F, 2), 0.0001F);
        assertEquals(0.75F, l.snap(0.75F, 0), 0.0001F, "unknown GUI scale: unchanged");
        StyleDef off = StyleDef.parse("o.json", JsonParser.parseString("{ \"format\": 1, \"layout\": { \"pixel_snap\": false } }"), p -> {});
        assertEquals(0.75F, off.layout().snap(0.75F, 3), 0.0001F);
    }

    @Test
    void textViewCanBeChosen() {
        StyleDef s = StyleDef.parse("t.json", JsonParser.parseString("{ \"format\": 1, \"view\": \"text\" }"), p -> {});
        assertEquals(StyleDef.VIEW_TEXT, s.view());
        assertTrue(!s.hybrid());
        assertTrue(s.withView(StyleDef.VIEW_HYBRID).hybrid());
    }

    @Test
    void itemKindOrder() {
        Set<String> keys = Set.of("statscope.item_kind.claymore", "statscope.item_kind.template.melee", "statscope.item_kind.armor.chest",
            "statscope.item_kind.template.armor");
        // Better Combat category with a key
        assertEquals("statscope.item_kind.claymore", key(ItemKind.forCategory("Claymore", keys::contains)));
        // category without a key: no kind, the next source decides
        assertNull(ItemKind.forCategory("battle_spoon", keys::contains));
        assertNull(ItemKind.forCategory(null, keys::contains));
        List<Supplier<Component>> none = List.of(() -> null, () -> null);
        List<Supplier<Component>> apotheosis = List.of(() -> null, () -> Component.translatable("loot_category.apotheosis.melee_weapon"));
        assertEquals("loot_category.apotheosis.melee_weapon", key(ItemKind.resolve(apotheosis, "melee", null, null, keys::contains)));
        assertEquals("statscope.item_kind.template.melee", key(ItemKind.resolve(none, "melee", null, null, keys::contains)));
        assertEquals("statscope.item_kind.armor.chest", key(ItemKind.resolve(none, "caster_armor", "chest", null, keys::contains)));
        // armor is named by its slot even if Apotheosis has a category for it
        assertEquals("statscope.item_kind.armor.chest", key(ItemKind.resolve(apotheosis, "armor", "chest", null, keys::contains)));
        assertEquals("statscope.item_kind.template.armor", key(ItemKind.resolve(none, "armor", "body", null, keys::contains)));
        assertEquals("Ring", ItemKind.resolve(none, "jewelry", null, Component.literal("Ring"), keys::contains).getString());
        assertNull(ItemKind.resolve(none, "shield", null, null, keys::contains));
    }

    @Test
    void shippedLanguagesHaveTheSameItemKinds() {
        var en = TestData.json("/assets/statscope/lang/en_us.json").getAsJsonObject();
        var de = TestData.json("/assets/statscope/lang/de_de.json").getAsJsonObject();
        assertEquals(en.keySet(), de.keySet());
        long kinds = en.keySet().stream().filter(k -> k.startsWith("statscope.item_kind.") && !k.contains(".template.") && !k.contains(".armor.")).count();
        assertEquals(36, kinds, "all Better Combat categories found in the jars of the dev instance");
    }

    /** Built like Apotheosis' {@code Affix.valueBounds}: " " + translatable("misc.apotheosis.affix_bounds", min, max). */
    private static MutableComponent bounds(String min, String max) {
        return CommonComponents.space().append(Component.translatable(Texts.AFFIX_BOUNDS_KEY, Component.literal(min), Component.literal(max))
            .withStyle(ChatFormatting.DARK_GRAY));
    }

    @Test
    void rangesFromTheComponentTree() {
        // stat affix: "+9.5 Attack Damage [8 - 12]" (phase 1 dump apotheosis-data.json, augmentingText)
        Component stat = Component.literal("+9.5 Attack Damage").append(bounds("8", "12"));
        assertEquals(List.of("8–12"), Texts.ranges(stat).stream().map(Component::getString).toList());
        // mob effect affix: level and duration ("[I - II] [00:10 - 00:40]")
        Component effect = Component.translatable("affix.apotheosis.target.desc.self", Component.translatable("effect.minecraft.speed"))
            .append(bounds("I", "II")).append(bounds("00:10", "00:40"));
        assertEquals(List.of("I–II", "00:10–00:40"), Texts.ranges(effect).stream().map(Component::getString).toList());
        assertEquals("effect.minecraft.speed", Texts.effectKey(effect));
        // nested inside an argument
        Component nested = Component.translatable("x", Component.literal("40%").append(bounds("40%", "60%")));
        assertEquals(List.of("40%–60%"), Texts.ranges(nested).stream().map(Component::getString).toList());
        assertTrue(Texts.ranges(Component.literal("no bounds")).isEmpty());
        assertNull(Texts.effectKey(Component.translatable("enchantment.minecraft.sharpness")));
    }

    @Test
    void smallTextHelpers() {
        Component tier = Component.translatable("rarity.core.5");
        // translated text is not available in the test, use a literal like RarityCore's output
        Component legendary = Component.literal("[Legendary]").withStyle(ChatFormatting.GOLD);
        assertEquals("Legendary", Texts.stripBrackets(legendary).getString());
        assertEquals("Mythical", Texts.stripBrackets(Component.literal("Mythical")).getString());
        assertTrue(tier.getContents() instanceof TranslatableContents);
        Texts.IconSplit sp = Texts.splitIcon(Component.literal(" +3 Armor"));
        assertEquals(0xE001, sp.icon());
        assertEquals("+3 Armor", sp.rest().getString());
        assertEquals(-1, Texts.splitIcon(Component.literal("+3 Armor")).icon());
        Component re = Texts.recolor(Component.literal("Power Level: 9").withStyle(ChatFormatting.BLUE), TextColor.fromRgb(0x123456));
        assertTrue(com.drehverschluss.statscope.core.classify.Keys.anyStyle(re, st -> TextColor.fromRgb(0x123456).equals(st.getColor())));
    }

    private static String key(Component c) {
        return c != null && c.getContents() instanceof TranslatableContents tc ? tc.getKey() : String.valueOf(c);
    }
}
