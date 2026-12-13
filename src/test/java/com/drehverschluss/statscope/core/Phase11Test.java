package com.drehverschluss.statscope.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.drehverschluss.statscope.core.compare.CompareResult;
import com.drehverschluss.statscope.core.compare.CompareRules.Polarity;
import com.drehverschluss.statscope.core.compare.CompareView;
import com.drehverschluss.statscope.core.compare.Comparison;
import com.drehverschluss.statscope.core.enchant.EnchantNames;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.text.Glyphs;
import com.drehverschluss.statscope.core.text.Texts;
import com.drehverschluss.statscope.core.view.hybrid.HybridElement;
import com.drehverschluss.statscope.core.view.hybrid.HybridView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.item.enchantment.Enchantment;
import org.junit.jupiter.api.Test;

/**
 * Phase 11 (0.1.4, concept 16.3): the icon of an enchantment line comes only from the enchantment's name, never from a
 * level glyph of an icon pack. Translations as in "Icons v.1.14" (checked in the zip): names
 * "§f&lt;icon&gt; §rProjectile Protection§r", levels "§f&lt;glyph&gt;§r" (level N = U+F0227 + N, over 10 from
 * apothic_enchanting with the same rule).
 */
class Phase11Test {
    private static final int PROJECTILE = 0xF801A, SHARPNESS = 0xF8020, BINDING = 0xF8002;
    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

    private static String g(int cp) {
        return Glyphs.toString(cp);
    }

    /** Level badge of the icon pack. */
    private static int level(int n) {
        return 0xF0227 + n;
    }

    private static final Map<String, String> ICONS = new HashMap<>();
    private static final Map<String, String> LEVELS_ONLY = new HashMap<>();
    private static final Map<String, String> VANILLA = new HashMap<>();

    static {
        for (Map<String, String> m : List.of(ICONS, LEVELS_ONLY, VANILLA)) {
            m.put("enchantment.test.lucid", "Lucid"); // no entry in the icon pack
            m.put("enchantment.minecraft.projectile_protection", "Projectile Protection");
            m.put("enchantment.minecraft.sharpness", "Sharpness");
            m.put("enchantment.minecraft.binding_curse", "Curse of Binding");
        }
        ICONS.put("enchantment.minecraft.projectile_protection", "§f" + g(PROJECTILE) + " §rProjectile Protection§r");
        ICONS.put("enchantment.minecraft.sharpness", "§f" + g(SHARPNESS) + " §rSharpness§r");
        ICONS.put("enchantment.minecraft.binding_curse", "§f" + g(BINDING) + " §rCurse of Binding§r");
        for (int n = 1; n <= 20; n++) {
            ICONS.put("enchantment.level." + n, "§f" + g(level(n)) + "§r");
            LEVELS_ONLY.put("enchantment.level." + n, "§f" + g(level(n)) + "§r");
            if (n <= 10) VANILLA.put("enchantment.level." + n, ROMAN[n]);
        }
    }

    /** Runs with a language like an icon pack (the game's language is restored afterwards). */
    private static <T> T with(Map<String, String> table, Supplier<T> body) {
        Language before = Language.getInstance();
        Language.inject(new Language() {
            @Override
            public String getOrDefault(String key, String fallback) {
                return table.getOrDefault(key, before.getOrDefault(key, fallback));
            }

            @Override
            public boolean has(String key) {
                return table.containsKey(key) || before.has(key);
            }

            @Override
            public boolean isDefaultRightToLeft() {
                return false;
            }

            @Override
            public FormattedCharSequence getVisualOrder(FormattedText text) {
                return before.getVisualOrder(text);
            }
        });
        try {
            return body.get();
        } finally {
            Language.inject(before);
        }
    }

    private static Holder<Enchantment> ench(String key, int maxLevel) {
        return Holder.direct(new Enchantment(Component.translatable(key),
            Enchantment.definition(HolderSet.direct(), 1, maxLevel, Enchantment.constantCost(1), Enchantment.constantCost(1), 1, EquipmentSlotGroup.ANY),
            HolderSet.direct(), DataComponentMap.EMPTY));
    }

    private static final Holder<Enchantment> LUCID = ench("enchantment.test.lucid", 3);
    private static final Holder<Enchantment> PROJECTILE_PROTECTION = ench("enchantment.minecraft.projectile_protection", 4);
    private static final Holder<Enchantment> SHARP = ench("enchantment.minecraft.sharpness", 5);

    /** Full name like {@code Enchantment.getFullname} for a curse (a direct holder has no tags): name red, level behind. */
    private static Component curseFullname(int lvl) {
        MutableComponent c = Component.translatable("enchantment.minecraft.binding_curse").copy();
        ComponentUtils.mergeStyles(c, Style.EMPTY.withColor(ChatFormatting.RED));
        return c.append(CommonComponents.SPACE).append(Component.translatable("enchantment.level." + lvl));
    }

    /** Flattened text with the styles resolved at this moment (the translations of the active language). */
    private static String text(Component c) {
        return c.getString();
    }

    private static String plain(String s) {
        return s.replaceAll("§.", "").replaceAll("\\s+", " ").strip();
    }

    /** Split, rest text and plain name, computed while the language is active. */
    private record Split(int icon, String rest, String plain, int oldIcon, String oldRest, Component restComponent) {}

    private static Split split(Holder<Enchantment> h, int lvl) {
        Component full = Enchantment.getFullname(h, lvl);
        return split(h.value().description(), full);
    }

    private static Split split(Component name, Component full) {
        Texts.IconSplit sp = EnchantNames.split(name, full);
        Texts.IconSplit old = Texts.splitIcon(full); // 0.1.3
        return new Split(sp.icon(), text(sp.rest()), EnchantNames.plainName(name, full), old.icon(), text(old.rest()), flatten(sp.rest()));
    }

    /** A copy of the text with resolved strings, so it stays readable after the language changes back. */
    private static Component flatten(Component c) {
        MutableComponent out = Component.empty();
        c.visit((style, s) -> {
            out.append(Component.literal(s).withStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    // ------------------------------------------------------------------------------------------------ split

    @Test
    void nameWithIconAndLevelGlyph() {
        Split s = with(ICONS, () -> split(PROJECTILE_PROTECTION, 4));
        assertEquals(PROJECTILE, s.icon(), "the icon of the name goes into the icon column");
        assertFalse(s.rest().contains(g(PROJECTILE)));
        assertTrue(s.rest().endsWith(g(level(4)) + "§r"), "the level stays behind the name: " + s.rest());
        assertEquals("Projectile Protection " + g(level(4)), plain(s.rest()));
        // the space behind the icon stands after "§f" and goes too, so names with and without icon line up (0.1.3 kept it)
        assertEquals("§f§rProjectile Protection§r §f" + g(level(4)) + "§r", s.rest());
        // the general split of a line gives the same for a name with icon
        assertEquals(s.oldIcon(), s.icon());
        assertEquals(s.oldRest(), s.rest());
    }

    @Test
    void nameWithoutIconKeepsTheLevelBehind() {
        Split s = with(ICONS, () -> split(LUCID, 2));
        assertEquals(-1, s.icon(), "no icon: the level glyph is not an icon");
        assertEquals("Lucid §f" + g(level(2)) + "§r", s.rest(), "the line stays whole");
        assertEquals(level(2), s.oldIcon(), "0.1.3 took the level badge as icon (the bug)");
        assertEquals("Lucid", plain(s.oldRest()));
    }

    @Test
    void romanNumeralsUnchanged() {
        for (Holder<Enchantment> h : List.of(LUCID, PROJECTILE_PROTECTION, SHARP)) {
            Split s = with(VANILLA, () -> split(h, 3));
            assertEquals(-1, s.icon());
            assertEquals(s.oldIcon(), s.icon());
            assertEquals(s.oldRest(), s.rest());
            assertTrue(s.rest().endsWith(" III"), s.rest());
        }
        assertEquals("Sharpness V", with(VANILLA, () -> split(SHARP, 5)).plain());
    }

    @Test
    void levelOverTen() {
        Split sharp = with(ICONS, () -> split(SHARP, 12));
        assertEquals(SHARPNESS, sharp.icon());
        assertEquals("Sharpness " + g(level(12)), plain(sharp.rest()));
        Split lucid = with(ICONS, () -> split(LUCID, 12));
        assertEquals(-1, lucid.icon());
        assertEquals("Lucid " + g(level(12)), plain(lucid.rest()));
        assertEquals(0xF0233, level(12), "apothic_enchanting: enchantment.level.12");
    }

    @Test
    void curseKeepsItsColor() {
        Split s = with(ICONS, () -> split(Component.translatable("enchantment.minecraft.binding_curse"), curseFullname(2)));
        assertEquals(BINDING, s.icon());
        assertEquals("Curse of Binding " + g(level(2)), plain(s.rest()));
        List<TextColor> colors = new ArrayList<>();
        s.restComponent().visit((style, part) -> {
            if (part.contains("Curse of Binding")) colors.add(style.getColor());
            return Optional.empty();
        }, Style.EMPTY);
        assertEquals(List.of(TextColor.fromLegacyFormat(ChatFormatting.RED)), colors);
        // Vanilla's gray for the others
        Split p = with(ICONS, () -> split(PROJECTILE_PROTECTION, 4));
        List<TextColor> gray = new ArrayList<>();
        p.restComponent().visit((style, part) -> {
            if (part.contains("Projectile")) gray.add(style.getColor());
            return Optional.empty();
        }, Style.EMPTY);
        assertEquals(List.of(TextColor.fromLegacyFormat(ChatFormatting.GRAY)), gray);
    }

    // ------------------------------------------------------------------------------------------------ plain name, identity

    @Test
    void plainNameKeepsTheLevel() {
        assertEquals("Projectile Protection " + g(level(4)), with(ICONS, () -> split(PROJECTILE_PROTECTION, 4)).plain());
        assertEquals("Lucid " + g(level(2)), with(ICONS, () -> split(LUCID, 2)).plain(), "0.1.3 removed the level here");
        assertEquals("Lucid II", with(VANILLA, () -> split(LUCID, 2)).plain());
    }

    @Test
    void identityTheSameWithAndWithoutIconInTheName() {
        // the same enchantment once with the pack's icon in front of the name, once without (only level glyphs)
        String withIcon = with(ICONS, () -> split(SHARP, 5)).plain();
        String without = with(LEVELS_ONLY, () -> split(SHARP, 5)).plain();
        assertEquals(without, withIcon);
        TooltipLine a = with(ICONS, () -> line(SHARP, "minecraft:sharpness", 5));
        TooltipLine b = with(LEVELS_ONLY, () -> line(SHARP, "minecraft:sharpness", 5));
        assertEquals(a.ident().key(), b.ident().key());
        assertEquals(a.ident().name().getString(), b.ident().name().getString());
        assertEquals(a.ident().value(), b.ident().value());
    }

    // ------------------------------------------------------------------------------------------------ lines, comparison, views

    /** An enchantment line like {@code EnchantmentReader} builds it (0.1.4), with resolved strings. */
    private static TooltipLine line(Holder<Enchantment> h, String id, int lvl) {
        Component full = Enchantment.getFullname(h, lvl);
        Component name = h.value().description();
        Texts.IconSplit sp = EnchantNames.split(name, full);
        return TooltipLine.data(flatten(full), SectionId.ENCHANTMENTS, "statscope", "data:enchantment", Visibility.ALWAYS)
            .withPayload(new Payload.Enchant(sp.icon(), flatten(sp.rest()), null))
            .withIdent(TooltipLine.Ident.of("ench:" + id, Component.literal(EnchantNames.plainName(name, full)), lvl));
    }

    private static TooltipModel model(List<TooltipLine> lines) {
        return new TooltipModel("armor", lines, false, true);
    }

    @Test
    void comparisonLineByLine() {
        // hovered: Projectile Protection IV (icon) and Lucid II (no icon); equipped: Projectile Protection II, Lucid I and
        // Sharpness III (lost)
        TooltipModel hovered = with(ICONS, () -> model(List.of(line(PROJECTILE_PROTECTION, "minecraft:projectile_protection", 4),
            line(LUCID, "test:lucid", 2))));
        TooltipModel equipped = with(ICONS, () -> model(List.of(line(PROJECTILE_PROTECTION, "minecraft:projectile_protection", 2),
            line(LUCID, "test:lucid", 1), line(SHARP, "minecraft:sharpness", 3))));
        CompareResult r = Comparison.compare(hovered, equipped, true, id -> Polarity.HIGHER);
        CompareResult.Mark pp = r.marks().get("ench:minecraft:projectile_protection");
        CompareResult.Mark lucid = r.marks().get("ench:test:lucid");
        assertNotNull(pp);
        assertNotNull(lucid);
        assertEquals("2", pp.amount(), "level difference without the info key");
        assertEquals("1", lucid.amount());
        assertEquals(CompareResult.Change.BETTER, lucid.change());
        assertEquals("Lucid " + g(level(1)), plain(lucid.equipped().getString()), "info key: the equipped one with its level");
        List<CompareResult.Lost> lost = r.lost().get(SectionId.ENCHANTMENTS);
        assertEquals(1, lost.size());
        assertEquals("Sharpness " + g(level(3)), lost.get(0).name().getString());

        // with the info key and numbers: the number counts, as before
        TooltipLine h = withValue(hovered.lines().get(1), "+2 Mana");
        TooltipLine e = withValue(equipped.lines().get(1), "+1 Mana");
        CompareResult n = Comparison.compare(model(List.of(h)), model(List.of(e)), true, id -> Polarity.HIGHER);
        assertEquals("1", n.marks().get("ench:test:lucid").amount());
    }

    private static TooltipLine withValue(TooltipLine l, String value) {
        Payload.Enchant en = (Payload.Enchant) l.payload();
        return l.withPayload(new Payload.Enchant(en.icon(), en.name(), Component.literal(value)));
    }

    @Test
    void spaceBehindTheIconGoesAlsoAcrossNodesAndForAttributes() {
        // icon and space in different text parts ("§f<icon>§r" + " Name")
        Component split = Component.empty().append(Component.literal("§f" + g(SHARPNESS) + "§r")).append(Component.literal(" Sharpness"));
        Texts.IconSplit a = Texts.splitIcon(split);
        assertEquals(SHARPNESS, a.icon());
        assertEquals("§f§rSharpness", a.rest().getString());
        // attribute icon packs: "§f<icon>§r +3 Armor" and "§f<icon> §r+3 Armor" give the same text
        assertEquals("§f§r+3 Armor", Texts.splitIcon(Component.literal("§f" + g(0x1CD03) + "§r +3 Armor")).rest().getString());
        assertEquals("§f§r+3 Armor", Texts.splitIcon(Component.literal("§f" + g(0x1CD03) + " §r+3 Armor")).rest().getString());
        // only one space goes
        assertEquals("§f §r Name", Texts.splitIcon(Component.literal("§f" + g(0x1CD03) + "  §r Name")).rest().getString());
    }

    @Test
    void lostNamesKeepTheLevelBadge() {
        String name = "Sharpness " + g(level(3));
        assertEquals(name, Texts.stripLeadingIcon(name), "a later glyph is no icon");
        // as in the lost line: the leading icon goes, then the formatting codes
        assertEquals("Sharpness", Texts.plainKeepGlyphs(Texts.stripLeadingIcon("§f" + g(SHARPNESS) + " §rSharpness")).getString());
        assertEquals("+3 Armor", Texts.plainKeepGlyphs(Texts.stripLeadingIcon(" §f" + g(0x1CD03) + "§r +3 Armor")).getString());
        Component c = Texts.plainKeepGlyphs(name);
        assertEquals(name, c.getString());
        List<TextColor> glyph = new ArrayList<>();
        c.visit((style, part) -> {
            if (part.contains(g(level(3)))) glyph.add(style.getColor());
            return Optional.empty();
        }, Style.EMPTY);
        assertEquals(List.of(TextColor.fromRgb(0xFFFFFF)), glyph, "the badge is not tinted by the line color");
        assertEquals("Lucid II", Texts.plainKeepGlyphs("§7Lucid  §fII§r ").getString());
    }

    private static StyleDef builtIn(String id) {
        return StyleDef.parse(id + ".json", TestData.json("/assets/statscope/statscope/styles/" + id + ".json"), s -> {});
    }

    /** Rows of the Hybrid view as [icon cell text or "-"] | rest. */
    private static List<String> enchantRows(TooltipModel m, StyleDef style, CompareView cv) {
        HybridView.Result res = HybridView.build(m, style, new HybridView.Options(false, false, null, 100, 0, cv), HybridViewTest.FAKE);
        List<String> out = new ArrayList<>();
        for (var e : res.elements()) {
            if (!(e.right().orElse(null) instanceof HybridElement.Row r)) continue;
            StringBuilder sb = new StringBuilder();
            for (HybridElement.Cell c : r.cells()) sb.append(c.text() != null ? c.text().getString() : "-").append("|");
            out.add(sb.toString());
        }
        return out;
    }

    @Test
    void hybridAndSecondStyleShowTheLevelBehindTheName() {
        TooltipModel m = with(ICONS, () -> model(List.of(line(PROJECTILE_PROTECTION, "minecraft:projectile_protection", 4),
            line(LUCID, "test:lucid", 2))));
        for (String id : new String[] {"hybrid", "diablo", "poe", "vanilla_plus"}) {
            List<String> rows = enchantRows(m, builtIn(id), null);
            String lucid = rows.stream().filter(s -> s.contains("Lucid")).findFirst().orElse(null);
            String pp = rows.stream().filter(s -> s.contains("Projectile")).findFirst().orElse(null);
            assertNotNull(lucid, id + ": " + rows);
            assertNotNull(pp, id + ": " + rows);
            assertTrue(lucid.indexOf(g(level(2))) > lucid.indexOf("Lucid"), id + ": level behind the name: " + lucid);
            assertTrue(pp.indexOf(g(PROJECTILE)) >= 0 && pp.indexOf(g(PROJECTILE)) < pp.indexOf("Projectile"), id + ": icon in front: " + pp);
            assertTrue(pp.indexOf(g(level(4))) > pp.indexOf("Projectile"), id + ": " + pp);
            assertNull(firstIconBefore(lucid, "Lucid"), id + ": nothing in front of Lucid: " + lucid);
        }
    }

    @Test
    void namesWithAndWithoutIconLineUp() {
        TooltipModel m = with(ICONS, () -> model(List.of(line(PROJECTILE_PROTECTION, "minecraft:projectile_protection", 4),
            line(LUCID, "test:lucid", 2))));
        for (String id : new String[] {"hybrid", "diablo", "vanilla_plus"}) {
            StyleDef style = builtIn(id);
            if (style.layout().iconColumn() <= 0) continue;
            HybridView.Result res = HybridView.build(m, style, new HybridView.Options(false, false, null, 100, 0), HybridViewTest.FAKE);
            int withIcon = -1, without = -1;
            for (var e : res.elements()) {
                if (!(e.right().orElse(null) instanceof HybridElement.Row r) || r.cells().size() < 2) continue;
                String name = r.cells().get(1).text() == null ? "" : r.cells().get(1).text().getString();
                if (name.contains("Projectile")) withIcon = r.cells().get(0).width();
                if (name.contains("Lucid")) without = r.cells().get(0).width();
            }
            assertTrue(withIcon > 0, id);
            assertEquals(withIcon, without, id + ": the same icon column, names line up");
            // FAKE measures 6 px per character: the glyph and a gap fit
            assertTrue(withIcon >= 6 + 2, id + ": " + withIcon);
        }
    }

    /** An icon glyph in the row text before the word, or null. */
    private static Integer firstIconBefore(String row, String word) {
        String before = row.substring(0, row.indexOf(word));
        int icon = Glyphs.firstIcon(before);
        return icon >= 0 ? icon : null;
    }
}
