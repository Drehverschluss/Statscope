package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.data.DataContext;
import com.drehverschluss.statscope.core.data.DataOutput;
import com.drehverschluss.statscope.core.model.AttributeEntry;
import com.drehverschluss.statscope.core.model.AttributePart;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.rules.CoreStatSpec;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.text.Glyphs;
import com.google.common.collect.LinkedListMultimap;
import com.google.common.collect.Multimap;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.neoforge.common.util.AttributeUtil;
import org.jetbrains.annotations.Nullable;

/**
 * Builds the attribute section from the item data (concept 3.3, 4.7): values from {@code stack.forEachModifier}
 * (includes Afterwear's wear), merged like NeoForge (base attributes over all operations, others per operation) and
 * worded with NeoForge's own formatting. Each modifier is split by its id into base, power level, affix or gem.
 * Integrations can add groups outside the vanilla slot groups (Curios slots, phase 3); their lines then replace the
 * integration's own text lines.
 */
public final class AttributeReader {
    /** Modifiers NeoForge must not show and Statscope does not count (hidden by other mods). */
    public record Skips(Set<ResourceLocation> ids, Set<EquipmentSlotGroup> groups) {
        public static final Skips NONE = new Skips(Set.of(), Set.of());
    }

    private record PartDesc(AttributePart.Kind kind, String prefix, @Nullable Component label, boolean star, @Nullable Component info) {}

    /** One total line before it is placed into core or base. */
    private record Built(Holder<Attribute> attr, AttributeEntry entry, MutableComponent text, Component value) {}

    /** A group of modifiers: a vanilla slot group or one of an integration. */
    private record Group(String id, @Nullable Component slotName, Multimap<Holder<Attribute>, AttributeModifier> mods, @Nullable String source) {}

    private AttributeReader() {}

    /**
     * Fills the core, base and affix lines and returns the slot name of the first group with attributes (type line).
     *
     * @param vanilla also the vanilla slot groups (only when NeoForge's attribute lines were taken over); the groups of
     *                integrations (Curios) are always read, their text lines are replaced by their own source
     */
    @Nullable
    public static Component read(ItemStack stack, Skips skips, boolean vanilla, List<CompatProvider> providers, DataContext ctx, DataOutput out) {
        List<PartDesc> descs = new ArrayList<>();
        for (CompatProvider p : providers) {
            p.describeModifiers(stack, ctx.style(), (kind, prefix, label, star, info) -> descs.add(new PartDesc(kind, prefix, label, star, info)));
        }
        List<Group> groups = new ArrayList<>();
        for (EquipmentSlotGroup group : vanilla ? EquipmentSlotGroup.values() : new EquipmentSlotGroup[0]) {
            if (skips.groups().contains(group)) continue;
            Multimap<Holder<Attribute>, AttributeModifier> mods = AttributeUtil.getSortedModifiers(stack, group);
            mods.values().removeIf(m -> skips.ids().contains(m.id()));
            if (!mods.isEmpty()) groups.add(new Group(group.getSerializedName(), slotName(group), mods, null));
        }
        for (CompatProvider p : providers) {
            p.attributeGroups(stack, ctx.player(), (id, name, mods, source) -> {
                Multimap<Holder<Attribute>, AttributeModifier> copy = LinkedListMultimap.create(mods);
                copy.values().removeIf(m -> skips.ids().contains(m.id()));
                if (!copy.isEmpty()) groups.add(new Group(id, name, copy, source));
            });
        }
        StyleDef style = ctx.style();
        List<Built> totals = new ArrayList<>();
        List<TooltipLine> affixLines = new ArrayList<>();
        Component firstSlot = null;
        boolean any = false;
        for (Group g : groups) {
            int before = totals.size() + affixLines.size();
            Map<Holder<Attribute>, List<AttributeModifier>> byAttr = new LinkedHashMap<>();
            for (Map.Entry<Holder<Attribute>, AttributeModifier> en : g.mods.entries()) {
                byAttr.computeIfAbsent(en.getKey(), k -> new ArrayList<>()).add(en.getValue());
            }
            for (Map.Entry<Holder<Attribute>, List<AttributeModifier>> en : byAttr.entrySet()) {
                readAttribute(g.id, en.getKey(), en.getValue(), descs, ctx, totals, affixLines);
            }
            if (totals.size() + affixLines.size() == before) continue;
            if (!any) firstSlot = g.slotName;
            any = true;
            if (g.source != null) out.activate(g.source);
        }
        if (!any) return null;
        if (vanilla) out.activate("statscope:attributes");
        // core stats of the template, then everything else as base stats
        Set<Built> core = new LinkedHashSet<>();
        for (CoreStatSpec spec : ctx.rules().coreStats(ctx.template())) {
            Built b = pickCore(stack, spec, totals, core);
            if (b != null) core.add(b);
        }
        boolean firstCore = true;
        for (Built b : core) {
            addTotal(b, SectionId.CORE, !firstCore, style, ctx, out);
            firstCore = false;
        }
        for (Built b : totals) {
            if (!core.contains(b)) addTotal(b, SectionId.BASE, false, style, ctx, out);
        }
        affixLines.forEach(out::add);
        if (out.powerLevel() > 1) powerFactor(stack, out);
        return firstSlot;
    }

    private static void readAttribute(String group, Holder<Attribute> attr, List<AttributeModifier> mods,
                                      List<PartDesc> descs, DataContext ctx, List<Built> totals, List<TooltipLine> affixLines) {
        Attribute a = attr.value();
        ResourceLocation attrId = attr.unwrapKey().map(k -> k.location()).orElse(ResourceLocation.withDefaultNamespace("unknown"));
        ResourceLocation baseId = a.getBaseId();
        AttributeModifier base = null;
        if (baseId != null) {
            for (AttributeModifier m : mods) {
                if (m.id().equals(baseId)) {
                    base = m;
                    break;
                }
            }
        }
        if (base != null) {
            // NeoForge's merging of base attributes: base value of the player + all operations in order
            double entityBase = ctx.player().getAttributeBaseValue(attr);
            double b = base.amount() + entityBase, amt = b;
            List<AttributeModifier> children = new ArrayList<>();
            for (AttributeModifier m : mods) {
                if (m == base) continue;
                children.add(m);
                switch (m.operation()) {
                    case ADD_VALUE -> b = amt = amt + m.amount();
                    case ADD_MULTIPLIED_BASE -> amt += m.amount() * b;
                    case ADD_MULTIPLIED_TOTAL -> amt *= 1 + m.amount();
                }
            }
            List<AttributePart> parts = new ArrayList<>();
            parts.add(new AttributePart(AttributePart.Kind.BASE, base.id(), Operation.ADD_VALUE, base.amount() + entityBase, null, false));
            for (AttributeModifier m : children) parts.add(part(m, descs));
            boolean merged = !children.isEmpty();
            MutableComponent text = a.toBaseComponent(amt, entityBase, merged, ctx.flag()).withStyle(merged ? ChatFormatting.GOLD : ChatFormatting.DARK_GREEN);
            AttributeEntry entry = entry(attrId, group, null, amt, parts);
            totals.add(new Built(attr, entry, text, a.toValueComponent(null, amt, ctx.flag())));
            affixLinesFor(attr, parts, descs, ctx, affixLines);
            return;
        }
        Map<Operation, List<AttributeModifier>> byOp = new EnumMap<>(Operation.class);
        for (AttributeModifier m : mods) {
            if (m.amount() != 0) byOp.computeIfAbsent(m.operation(), k -> new ArrayList<>()).add(m);
        }
        for (Map.Entry<Operation, List<AttributeModifier>> en : byOp.entrySet()) {
            List<AttributeModifier> list = en.getValue();
            double sum = 0;
            for (AttributeModifier m : list) sum += m.amount();
            if (sum == 0) continue;
            List<AttributePart> parts = new ArrayList<>();
            for (AttributeModifier m : list) parts.add(part(m, descs));
            AttributeEntry entry = entry(attrId, group, en.getKey(), sum, parts);
            if (entry.affixOnly()) {
                affixLinesFor(attr, parts, descs, ctx, affixLines);
                continue;
            }
            MutableComponent text;
            if (list.size() == 1) {
                text = a.toComponent(list.get(0), ctx.flag());
            } else {
                text = a.toComponent(new AttributeModifier(AttributeUtil.FAKE_MERGED_ID, sum, en.getKey()), ctx.flag());
                text = text.withStyle(text.getStyle().withColor(a.getMergedStyle(sum > 0)));
            }
            totals.add(new Built(attr, entry, text, signedValue(a, en.getKey(), sum, ctx)));
            affixLinesFor(attr, parts, descs, ctx, affixLines);
        }
    }

    /** "+35%" / "-46%" / "+3" like NeoForge's plus/take lines. */
    private static Component signedValue(Attribute a, Operation op, double amount, DataContext ctx) {
        MutableComponent v = a.toValueComponent(op, Math.abs(amount), ctx.flag());
        return Component.literal(amount < 0 ? "-" : "+").append(v);
    }

    private static AttributeEntry entry(ResourceLocation attr, String group, @Nullable Operation op, double total, List<AttributePart> parts) {
        boolean improved = false, star = false;
        for (AttributePart p : parts) {
            if (p.kind() == AttributePart.Kind.AFFIX || p.kind() == AttributePart.Kind.GEM) improved = true;
            if (p.star()) star = true;
        }
        return new AttributeEntry(attr, group, op, total, List.copyOf(parts), improved, star);
    }

    private static AttributePart part(AttributeModifier m, List<PartDesc> descs) {
        String id = m.id().toString();
        PartDesc best = null;
        for (PartDesc d : descs) {
            if (id.startsWith(d.prefix) && (best == null || d.prefix.length() > best.prefix.length())) best = d;
        }
        if (best == null) return new AttributePart(AttributePart.Kind.BASE, m.id(), m.operation(), m.amount(), null, false);
        return new AttributePart(best.kind, m.id(), m.operation(), m.amount(), best.label, best.star);
    }

    /** "◆ +9.5 Attack Damage" in the affix section, one line per affix modifier (concept 3.3). */
    private static void affixLinesFor(Holder<Attribute> attr, List<AttributePart> parts, List<PartDesc> descs, DataContext ctx, List<TooltipLine> out) {
        StyleDef.Bullets bullets = ctx.style().bullets();
        for (AttributePart p : parts) {
            if (p.kind() != AttributePart.Kind.AFFIX) continue;
            Attribute a = attr.value();
            MutableComponent text = a.toComponent(new AttributeModifier(p.modifierId(), p.amount(), p.operation()), ctx.flag());
            String bullet = p.star() ? bullets.affixStar() : bullets.affix();
            Style color = Style.EMPTY.withColor(ctx.style().colors().affix());
            Stat stat = stat(attr, text, ctx.style().colors().affix(), signedValue(a, p.operation(), p.amount(), ctx), p.star());
            out.add(TooltipLine.data(iconLine(bullet, color, stat), SectionId.AFFIXES, "statscope", "data:affix_stat", Visibility.ALWAYS)
                .withPayload(stat.payload));
            PartDesc d = descOf(p, descs);
            if (d != null && d.info != null) {
                out.add(TooltipLine.data(Component.literal("   ").append(d.info), SectionId.AFFIXES, "statscope", "data:affix_stat_info", Visibility.CTRL));
            }
        }
    }

    @Nullable
    private static PartDesc descOf(AttributePart p, List<PartDesc> descs) {
        String id = p.modifierId().toString();
        PartDesc best = null;
        for (PartDesc d : descs) {
            if (id.startsWith(d.prefix) && (best == null || d.prefix.length() > best.prefix.length())) best = d;
        }
        return best;
    }

    /**
     * @param named the breakdown names its attribute ("Attack Speed: 1 base · +78% Graceful"); used for the core stats
     *              after the first, which share one small line in the hybrid view
     */
    private static void addTotal(Built b, SectionId section, boolean named, StyleDef style, DataContext ctx, DataOutput out) {
        AttributeEntry e = b.entry;
        TextColor improved = e.improved() ? style.colors().improved() : null;
        Stat stat = stat(b.attr, b.text, improved, b.value, e.star());
        MutableComponent line = iconLine(style.bullets().base(), Style.EMPTY, stat);
        if (e.star()) line.append(Component.literal(" " + style.bullets().star()).withStyle(Style.EMPTY.withColor(style.hybridColors().star())));
        out.add(TooltipLine.data(line, section, "statscope", section == SectionId.CORE ? "data:core" : "data:base", Visibility.ALWAYS)
            .withAttribute(e).withPayload(stat.payload));
        if (e.parts().size() > 1 || e.improved()) breakdown(b, section, named, style, ctx, out);
    }

    /**
     * With the info key, one line per value (concept 3.3): "21.2 base · +10 Perfect Ballast Gem · +9.5 Violent", gem
     * names in the style's breakdown color. The line carries the attribute entry, so a view can place it under its value.
     */
    private static void breakdown(Built b, SectionId section, boolean named, StyleDef style, DataContext ctx, DataOutput out) {
        Attribute a = b.attr.value();
        Style dim = Style.EMPTY.withColor(style.hybridColors().status());
        MutableComponent l = Component.empty();
        if (named) {
            String name = Component.translatable(a.getDescriptionId()).getString();
            int icon = Glyphs.firstIcon(name);
            if (icon >= 0) name = Glyphs.strip(name, icon);
            l.append(Component.literal(name.strip() + ": ").withStyle(dim));
        }
        boolean first = true;
        for (AttributePart p : b.entry.parts()) {
            Component value;
            if (b.entry.operation() == null && p.kind() == AttributePart.Kind.BASE && p.modifierId().equals(a.getBaseId())) {
                value = a.toValueComponent(null, p.amount(), ctx.flag());
            } else {
                MutableComponent v = a.toValueComponent(p.operation(), Math.abs(p.amount()), ctx.flag());
                value = Component.literal(p.amount() < 0 ? "-" : "+").append(v);
            }
            Component label = switch (p.kind()) {
                case BASE -> Component.translatable("statscope.part.base").withStyle(dim);
                case POWER -> Component.translatable("statscope.part.power").withStyle(dim);
                case AFFIX -> (p.label() != null ? Component.literal(p.label().getString()) : Component.translatable("statscope.part.affix")).withStyle(dim);
                case GEM -> Component.literal(p.label() != null ? p.label().getString() : "?")
                    .withStyle(Style.EMPTY.withColor(style.hybridColors().breakdownGem()));
            };
            if (!first) l.append(Component.literal(" · ").withStyle(dim));
            first = false;
            l.append(Component.translatable("statscope.breakdown", Component.literal(value.getString()).withStyle(dim), label));
            if (p.operation() == Operation.ADD_MULTIPLIED_TOTAL && b.entry.operation() == null) l.append(Component.literal(" ×").withStyle(dim));
        }
        MutableComponent line = Component.literal("   " + style.bullets().breakdown()).withStyle(dim).append(l);
        out.add(TooltipLine.data(line, section, "statscope", "data:breakdown", Visibility.CTRL).withAttribute(b.entry)
            .withPayload(new Payload.Paragraph("breakdown", l, false, null)));
    }

    /** Icon and text of an attribute line, split for the icon column. */
    private record Stat(int icon, MutableComponent body, Payload.Stat payload) {}

    /**
     * Splits the icon glyph off the attribute name (concept 4.2) and builds the payload: value, name and "value name"
     * without the icon, in the line color (or the override, e.g. "improved").
     */
    private static Stat stat(Holder<Attribute> attr, Component text, @Nullable TextColor override, Component value, boolean star) {
        String s = text.getString();
        String nameString = Component.translatable(attr.value().getDescriptionId()).getString();
        int icon = Glyphs.firstIcon(nameString);
        if (icon >= 0) {
            s = Glyphs.strip(s, icon);
            nameString = Glyphs.strip(nameString, icon);
        }
        Style st = text.getStyle();
        if (override != null) st = st.withColor(override);
        MutableComponent body = Component.literal(s.strip()).withStyle(st);
        Component name = Component.literal(nameString.strip()).withStyle(st);
        Component v = Component.literal(value.getString().strip()).withStyle(st);
        return new Stat(icon, body, new Payload.Stat(icon, v, name, body, star));
    }

    /** "&lt;bullet&gt;&lt;icon&gt; 30.7 Attack Damage" for the text view (concept 4.2). */
    private static MutableComponent iconLine(String bullet, Style bulletStyle, Stat stat) {
        MutableComponent c = Component.empty();
        if (!bullet.isEmpty()) c.append(Component.literal(bullet).withStyle(bulletStyle));
        if (stat.icon >= 0) c.append(Component.literal(Glyphs.toString(stat.icon) + " ").withStyle(ChatFormatting.WHITE));
        c.append(stat.body);
        return c;
    }

    @Nullable
    private static Built pickCore(ItemStack stack, CoreStatSpec spec, List<Built> totals, Set<Built> taken) {
        if (spec.firstAttribute()) {
            ItemAttributeModifiers comp = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
            for (ItemAttributeModifiers.Entry en : comp.modifiers()) {
                for (Built b : totals) {
                    if (!taken.contains(b) && b.attr.equals(en.attribute())) return b;
                }
            }
            Built best = null;
            for (Built b : totals) {
                if (taken.contains(b)) continue;
                boolean pct = isPercent(b.entry.operation());
                if (best == null || pct && !isPercent(best.entry.operation())
                    || pct == isPercent(best.entry.operation()) && Math.abs(b.entry.total()) > Math.abs(best.entry.total())) best = b;
            }
            return best;
        }
        Built best = null;
        for (ResourceLocation id : spec.attributes()) {
            for (Built b : totals) {
                if (taken.contains(b) || !b.entry.attribute().equals(id)) continue;
                if (spec.pick() == CoreStatSpec.Pick.FIRST) return b;
                if (best == null || b.entry.total() > best.entry.total()) best = b;
            }
        }
        return best;
    }

    private static boolean isPercent(@Nullable Operation op) {
        return op != null && op != Operation.ADD_VALUE;
    }

    /**
     * Power level factor with the info key (concept 4.5): current value ÷ value of the item's default modifier with the
     * same id (armor exact, weapons rounded because Dungeon Difficulty adds a random spread). The defaults are the
     * prototype component, or the item's own defaults if that is empty (armor keeps them outside the component).
     */
    private static void powerFactor(ItemStack stack, DataOutput out) {
        ItemAttributeModifiers cur = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        ItemAttributeModifiers proto = defaults(stack);
        Double factor = null;
        outer:
        for (ItemAttributeModifiers.Entry c : cur.modifiers()) {
            if (c.modifier().operation() != Operation.ADD_VALUE) continue;
            for (ItemAttributeModifiers.Entry p : proto.modifiers()) {
                if (p.attribute().equals(c.attribute()) && p.modifier().id().equals(c.modifier().id()) && p.modifier().amount() != 0) {
                    factor = c.modifier().amount() / p.modifier().amount();
                    break outer;
                }
            }
        }
        Component line = factor == null
            ? Component.translatable("statscope.power.level", out.powerLevel())
            : Component.translatable("statscope.power.factor", out.powerLevel(), String.format(java.util.Locale.ROOT, "%.2f", factor));
        TooltipLine l = TooltipLine.data(line.copy().withStyle(ChatFormatting.DARK_GRAY), SectionId.TYPE, "dungeon_difficulty", "data:power_factor", Visibility.CTRL).withOrder(50);
        if (factor != null) {
            // the hybrid view puts only "×1.80" behind "Power Level: 9" in the status line
            l = l.withPayload(new Payload.Paragraph("power_factor", Component.literal("×" + String.format(java.util.Locale.ROOT, "%.2f", factor)), false, null));
        }
        out.add(l);
    }

    /** Default modifiers of the item: its prototype component, else the item's own defaults (ArmorItem). */
    static ItemAttributeModifiers defaults(ItemStack stack) {
        ItemAttributeModifiers proto = stack.getPrototype().getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        if (!proto.modifiers().isEmpty()) return proto;
        return stack.getItem().getDefaultAttributeModifiers(stack.getItem().getDefaultInstance());
    }

    /** Readable name of a slot group for the type line ("Main Hand"), or null for "any". */
    @Nullable
    public static Component slotName(EquipmentSlotGroup g) {
        return g == EquipmentSlotGroup.ANY ? null : Component.translatable("statscope.slot." + g.getSerializedName());
    }
}
