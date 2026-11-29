package com.drehverschluss.statscope.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.view.hybrid.HybridElement;
import com.drehverschluss.statscope.core.view.hybrid.HybridView;
import com.drehverschluss.statscope.core.view.hybrid.Measure;
import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.junit.jupiter.api.Test;

/** Layout of the hybrid view with a fixed-width fake font (6 px per character). */
class HybridViewTest {
    /** Every character is 6 px wide; wrapping at spaces like the game's splitter. */
    static final Measure FAKE = new Measure() {
        @Override
        public int width(FormattedText text) {
            return text.getString().codePointCount(0, text.getString().length()) * 6;
        }

        @Override
        public List<FormattedText> wrap(FormattedText text, int width) {
            List<FormattedText> out = new ArrayList<>();
            StringBuilder line = new StringBuilder();
            for (String word : text.getString().split(" ")) {
                String next = line.isEmpty() ? word : line + " " + word;
                if (next.length() * 6 > width && !line.isEmpty()) {
                    out.add(FormattedText.of(line.toString()));
                    line = new StringBuilder(word);
                } else {
                    line = new StringBuilder(next);
                }
            }
            if (!line.isEmpty()) out.add(FormattedText.of(line.toString()));
            return out;
        }

        @Override
        public int width(TooltipComponent component) {
            return 50;
        }
    };

    private static StyleDef style() {
        return StyleDef.parse("hybrid.json", TestData.json("/assets/statscope/statscope/styles/hybrid.json"), s -> {});
    }

    private static TooltipLine stat(SectionId section, String value, String name, int order) {
        Component text = Component.literal(value + " " + name);
        return TooltipLine.data(text, section, "statscope", section == SectionId.CORE ? "data:core" : "data:base", Visibility.ALWAYS)
            .withOrder(order).withPayload(new Payload.Stat(-1, Component.literal(value), Component.literal(name), text, false));
    }

    private static List<HybridElement> elements(HybridView.Result r) {
        List<HybridElement> out = new ArrayList<>();
        for (Either<FormattedText, TooltipComponent> e : r.elements()) {
            out.add((HybridElement) e.right().orElseThrow());
        }
        return out;
    }

    private static String text(HybridElement.Row row) {
        StringBuilder sb = new StringBuilder();
        for (HybridElement.Cell c : row.cells()) if (c.text() != null) sb.append(c.text().getString());
        return sb.toString();
    }

    /** Phase 3.5: an enchantment row (icon column, name, small numbers) and the same line in the text view. */
    @Test
    void enchantmentRowInBothViews() {
        Component name = Component.literal("Sharpness V");
        Component value = Component.literal("+3 Attack Damage");
        int icon = 0xF8020;
        Component full = Component.literal(new String(Character.toChars(icon)) + " Sharpness V");
        TooltipLine ench = TooltipLine.data(Component.empty().append(full).append("  ").append(value), SectionId.ENCHANTMENTS, "statscope",
            "data:enchantment", Visibility.ALWAYS).withPayload(new com.drehverschluss.statscope.core.model.Payload.Enchant(icon, name, value));
        TooltipLine desc = TooltipLine.data(Component.literal("   Increases the damage of the item."), SectionId.ENCHANTMENTS, "statscope",
            "data:enchantment_description", Visibility.CTRL)
            .withPayload(new com.drehverschluss.statscope.core.model.Payload.Paragraph("enchantment_info", Component.literal("Increases the damage of the item."), false, null));
        TooltipModel model = new TooltipModel("melee", List.of(ench, desc), false, true);

        HybridView.Result r = HybridView.build(model, style(), new HybridView.Options(false, false, null, 100, 0), FAKE);
        List<HybridElement.Row> rows = new ArrayList<>();
        for (var e : r.elements()) e.right().ifPresent(c -> {
            if (c instanceof HybridElement.Row row) rows.add(row);
        });
        assertEquals(1, rows.size(), "description only with Ctrl");
        HybridElement.Row row = rows.get(0);
        assertEquals(icon, row.cells().get(0).text().getString().codePointAt(0), "icon in the icon column");
        assertEquals("Sharpness V  +3 Attack Damage", text(row).substring(text(row).indexOf('S')));
        assertTrue(row.cells().get(row.cells().size() - 1).scale() < 1F, "numbers in small type");

        HybridView.Result ctrl = HybridView.build(model, style(), new HybridView.Options(false, true, null, 100, 0), FAKE);
        long rowsCtrl = ctrl.elements().stream().filter(e -> e.right().isPresent() && e.right().get() instanceof HybridElement.Row).count();
        assertEquals(2, rowsCtrl, "with Ctrl the description follows");

        var text = com.drehverschluss.statscope.core.view.TextView.build(model, style(), new com.drehverschluss.statscope.core.view.TextView.Options(false, false, false, null));
        assertTrue(text.stream().anyMatch(e -> e.left().map(t -> t.getString().endsWith("Sharpness V  +3 Attack Damage")).orElse(false)), "text view: " + text);
    }

    @Test
    void widthCoversTitleAndWidestRow() {
        List<TooltipLine> lines = List.of(stat(SectionId.CORE, "30.7", "Attack Damage", 0), stat(SectionId.BASE, "+3%", "Spell Haste", 0));
        HybridView.Result r = HybridView.build(new TooltipModel("melee", lines, false, true), style(), new HybridView.Options(false, false, null, 300, 0), FAKE);
        assertEquals(300, r.layout().width(), "the title with its indent is wider than every row");
        HybridView.Result narrow = HybridView.build(new TooltipModel("melee", lines, false, true), style(), new HybridView.Options(false, false, null, 10, 0), FAKE);
        int widest = 0;
        for (HybridElement e : elements(narrow)) widest = Math.max(widest, e.naturalWidth());
        assertEquals(widest, narrow.layout().width());
    }

    @Test
    void bigCoreStatIsCenteredAndScaled() {
        List<TooltipLine> lines = List.of(stat(SectionId.CORE, "30.7", "Attack Damage", 0), stat(SectionId.CORE, "1.78", "Attack Speed", 1));
        StyleDef st = style();
        HybridView.Result r = HybridView.build(new TooltipModel("melee", lines, false, true), st, new HybridView.Options(false, false, null, 200, 0), FAKE);
        List<HybridElement> el = elements(r);
        HybridElement.Row big = (HybridElement.Row) el.get(0);
        assertEquals("center", big.align());
        assertEquals(st.coreStats().scale(), big.cells().get(0).scale(), 0.001F, "the number is drawn big");
        assertEquals("30.7 Attack Damage", text(big));
        assertTrue(big.height() > st.layout().lineHeight(), "the big line is higher than a normal line");
        HybridElement.Row small = (HybridElement.Row) el.get(1);
        assertEquals("1.78 Attack Speed", text(small));
        assertEquals(st.layout().smallScale(), small.cells().get(0).scale(), 0.001F);
        // the smaller name sits on the baseline of the big number
        assertTrue(big.cells().get(1).yOffset() > 0);
    }

    @Test
    void separatorOnlyBetweenGroups() {
        List<TooltipLine> lines = List.of(
            stat(SectionId.CORE, "30.7", "Attack Damage", 0),
            stat(SectionId.BASE, "+3%", "Spell Haste", 0),
            TooltipLine.data(Component.literal("◆ fire"), SectionId.AFFIXES, "x", "data:affix", Visibility.ALWAYS),
            TooltipLine.data(Component.literal("◆ burn"), SectionId.EFFECTS, "x", "data:affix", Visibility.ALWAYS));
        HybridView.Result r = HybridView.build(new TooltipModel("melee", lines, false, true), style(), new HybridView.Options(false, false, null, 100, 0), FAKE);
        List<HybridElement> el = elements(r);
        long separators = el.stream().filter(e -> e instanceof HybridElement.Separator).count();
        long spacers = el.stream().filter(e -> e instanceof HybridElement.Spacer).count();
        assertEquals(2, separators, "core | base | affixes+effects");
        assertEquals(1, spacers, "small gap between affixes and effects of the same group");
    }

    @Test
    void longParagraphWrapsWithoutLosingText() {
        String desc = "Attacks have a 55% chance to also hit up to 5 nearby enemies and this sentence is long enough to wrap twice over";
        Component body = Component.literal(desc);
        List<TooltipLine> lines = List.of(TooltipLine.data(body, SectionId.EFFECTS, "x", "data:affix", Visibility.ALWAYS)
            .withPayload(new Payload.Paragraph("effect", body, false, null)));
        StyleDef st = style();
        HybridView.Result r = HybridView.build(new TooltipModel("melee", lines, false, true), st, new HybridView.Options(false, false, null, 50, 0), FAKE);
        List<HybridElement.Row> rows = elements(r).stream().filter(e -> e instanceof HybridElement.Row).map(e -> (HybridElement.Row) e).toList();
        assertTrue(rows.size() >= 2, "wrapped into several rows");
        StringBuilder all = new StringBuilder();
        for (HybridElement.Row row : rows) {
            assertTrue(row.naturalWidth() <= st.layout().wrapWidth(), "no row wider than the wrap width: " + row.naturalWidth());
            String t = text(row).replaceFirst("^" + st.bullets().effect(), "");
            all.append(all.isEmpty() ? "" : " ").append(t);
        }
        assertEquals(desc, all.toString());
        // continuation rows start under the text, not under the bullet (hanging indent)
        assertTrue(rows.get(1).cells().get(0).text() == null && rows.get(1).cells().get(0).width() > 0);
    }

    @Test
    void keyLinesGetTheGoldBar() {
        List<TooltipLine> lines = List.of(
            stat(SectionId.BASE, "+3%", "Spell Haste", 0),
            TooltipLine.data(Component.literal("Violent · 5–8 · Roll 75%"), SectionId.BASE, "x", "data:breakdown", Visibility.CTRL));
        StyleDef st = style();
        HybridView.Result off = HybridView.build(new TooltipModel("melee", lines, false, true), st, new HybridView.Options(false, false, null, 50, 0), FAKE);
        assertEquals(1, elements(off).size(), "the info line needs Ctrl");
        HybridView.Result on = HybridView.build(new TooltipModel("melee", lines, false, true), st, new HybridView.Options(false, true, null, 50, 0), FAKE);
        HybridElement.Row info = (HybridElement.Row) elements(on).get(1);
        assertTrue(info.accent());
        assertEquals(st.layout().accentIndent(), info.indent());
    }

    @Test
    void infoKeyBreakdownSitsUnderItsValueAndFactorJoinsTheStatusLine() {
        TooltipLine big = stat(SectionId.CORE, "40.7", "Attack Damage", 0);
        var entry = new com.drehverschluss.statscope.core.model.AttributeEntry(net.minecraft.resources.ResourceLocation.parse("minecraft:generic.attack_damage"),
            "mainhand", null, 40.7, List.of(), true, false);
        big = big.withAttribute(entry);
        Component bd = Component.literal("21.2 base · +10 Perfect Ballast · +9.5 Violent");
        TooltipLine breakdown = TooltipLine.data(bd, SectionId.CORE, "statscope", "data:breakdown", Visibility.CTRL).withAttribute(entry)
            .withPayload(new Payload.Paragraph("breakdown", bd, false, null));
        TooltipLine small = stat(SectionId.CORE, "1.78", "Attack Speed", 1);
        TooltipLine pl = TooltipLine.data(Component.literal("Power Level: 9"), SectionId.TYPE, "dd", "dungeon_difficulty_power_level", Visibility.ALWAYS);
        TooltipLine factor = TooltipLine.data(Component.literal("Power Level 9 · ×1.76"), SectionId.TYPE, "dd", "data:power_factor", Visibility.CTRL)
            .withPayload(new Payload.Paragraph("power_factor", Component.literal("×1.76"), false, null));
        StyleDef st = style();
        HybridView.Result r = HybridView.build(new TooltipModel("melee", List.of(pl, factor, big, breakdown, small), false, true), st,
            new HybridView.Options(false, true, null, 50, 0), FAKE);
        List<HybridElement.Row> rows = elements(r).stream().filter(e -> e instanceof HybridElement.Row).map(e -> (HybridElement.Row) e).toList();
        assertEquals("Power Level: 9 ×1.76", text(rows.get(0)));
        assertEquals("40.7 Attack Damage", text(rows.get(1)));
        assertEquals(bd.getString(), text(rows.get(2)), "breakdown directly under the big value");
        assertTrue(rows.get(2).accent());
        assertEquals(st.layout().smallScale(), rows.get(2).cells().get(0).scale(), 0.001F, "info lines are small");
        assertEquals("1.78 Attack Speed", text(rows.get(3)));
        // without the key: no factor, no breakdown
        HybridView.Result off = HybridView.build(new TooltipModel("melee", List.of(pl, factor, big, breakdown, small), false, true), st,
            new HybridView.Options(false, false, null, 50, 0), FAKE);
        List<HybridElement.Row> offRows = elements(off).stream().filter(e -> e instanceof HybridElement.Row).map(e -> (HybridElement.Row) e).toList();
        assertEquals("Power Level: 9", text(offRows.get(0)));
        assertEquals(3, offRows.size());
    }

    @Test
    void afterwearStateWithoutPercentUnlessInfoKey() {
        Component worn = Component.translatable("integrity.afterwear.pristine", 100);
        TooltipLine dur = TooltipLine.data(Component.literal("2031 / 2031"), SectionId.FOOTER, "statscope", "data:durability", Visibility.ALWAYS)
            .withOrder(-10).withPayload(new Payload.Durability(2031, 2031));
        TooltipLine aw = new TooltipLine(Either.left(Component.literal("Pristine (100%)")), SectionId.FOOTER,
            com.drehverschluss.statscope.core.model.Origin.KEY, "afterwear", "afterwear_integrity", Visibility.ALWAYS, 3, null, false, 0, null, null);
        StyleDef st = style();
        HybridView.Result r = HybridView.build(new TooltipModel("melee", List.of(dur, aw), false, true), st, new HybridView.Options(false, false, null, 50, 0), FAKE);
        List<HybridElement> el = elements(r);
        assertTrue(el.get(0) instanceof HybridElement.Bar);
        assertEquals("2031 / 2031 · Pristine", text((HybridElement.Row) el.get(1)));
        HybridView.Result ctrl = HybridView.build(new TooltipModel("melee", List.of(dur, aw), false, true), st, new HybridView.Options(false, true, null, 50, 0), FAKE);
        assertEquals("2031 / 2031 · Pristine (100%)", text((HybridElement.Row) elements(ctrl).get(1)));
        assertNotNull(worn);
    }

    @Test
    void iconColumnAlignsNumbers() {
        Component withIcon = Component.literal("+3 Armor");
        TooltipLine a = TooltipLine.data(withIcon, SectionId.BASE, "statscope", "data:base", Visibility.ALWAYS)
            .withPayload(new Payload.Stat(0xE001, Component.literal("+3"), Component.literal("Armor"), withIcon, false));
        TooltipLine b = stat(SectionId.BASE, "+1", "Luck", 1);
        HybridView.Result r = HybridView.build(new TooltipModel("armor", List.of(a, b), false, true), style(), new HybridView.Options(false, false, null, 50, 0), FAKE);
        List<HybridElement> el = elements(r);
        HybridElement.Row ra = (HybridElement.Row) el.get(0), rb = (HybridElement.Row) el.get(1);
        assertEquals(ra.cells().get(0).width(), rb.cells().get(0).width(), "the icon column has the same width with and without icon");
        assertNotNull(ra.cells().get(0).text());
        assertFalse(rb.cells().get(0).text() != null, "no icon: empty column");
    }
}
