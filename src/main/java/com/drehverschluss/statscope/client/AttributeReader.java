package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.data.DataContext;
import com.drehverschluss.statscope.core.data.DataOutput;
import com.drehverschluss.statscope.core.enchant.AttackRange;
import com.drehverschluss.statscope.core.enchant.Totals;
import com.drehverschluss.statscope.core.model.AttributeEntry;
import com.drehverschluss.statscope.core.model.AttributePart;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.StatLines;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.rules.CorePick;
import com.drehverschluss.statscope.core.rules.CoreStatSpec;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.text.Glyphs;
import com.drehverschluss.statscope.core.text.Texts;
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
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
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

    /**
     * One total line before it is placed into core or base.
     *
     * @param addBase    sum of the flat values (what "multiplied base" modifiers multiply)
     * @param entityBase base value of the player that is part of the total (merged base attributes)
     * @param baseLine   merged base attribute ("12.5 Attack Damage" without a sign)
     * @param info       own breakdown for the info key instead of the parts (attack range), or null
     * @param nameKey    translation key of the name if it is not the attribute's (attack range), or null
     */
    private record Built(Holder<Attribute> attr, AttributeEntry entry, MutableComponent text, Component value, double addBase, double entityBase,
                         boolean baseLine, @Nullable Component info, @Nullable String nameKey) {
        Built(Holder<Attribute> attr, AttributeEntry entry, MutableComponent text, Component value, double addBase, double entityBase, boolean baseLine) {
            this(attr, entry, text, value, addBase, entityBase, baseLine, null, null);
        }
    }

    /**
     * Better Combat's attack range of the item (concept 14.3), shared by the range line and the renamed affix lines.
     *
     * @param groups     held groups whose entity interaction range goes into the attack range
     * @param modifiers  the item's entity interaction range modifiers in these groups
     * @param weaponName item kind for the range bonus in the breakdown ("Claymore"), or null
     */
    private record Range(AttackRange.Result result, Set<String> groups, List<AttributeModifier> modifiers, @Nullable Component weaponName) {}

    /** Groups whose modifiers act while the item is held in the main hand. */
    private static final Set<String> HELD = Set.of("mainhand", "hand", "any");
    /** Better Combat's translation key of the attack range (icon packs give it an icon). */
    public static final String ATTACK_RANGE_KEY = "attribute.name.generic.attack_range";
    /** Data source of the attack range: Better Combat's (and Apothic Combat's) range lines are replaced. */
    public static final String RANGE_SOURCE = "bettercombat:range";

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
    public static Component read(ItemStack stack, Skips skips, boolean vanilla, List<CompatProvider> providers, DataContext ctx, DataOutput out,
                                 EnchantmentReader.Result ench) {
        List<PartDesc> descs = new ArrayList<>();
        for (EnchantmentReader.ModifierOwner o : ench.owners()) descs.add(new PartDesc(AttributePart.Kind.ENCHANT, o.prefix(), o.label(), false, null));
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
        Range range = vanilla ? range(stack, providers, groups, ctx) : null;
        List<EnchantmentReader.Share> shares = new ArrayList<>(ench.shares());
        List<Built> totals = new ArrayList<>();
        List<StatLines.AffixGroup> affixLines = new ArrayList<>();
        Component firstSlot = null;
        boolean any = false;
        for (Group g : groups) {
            int before = totals.size() + affixLines.size();
            Map<Holder<Attribute>, List<AttributeModifier>> byAttr = new LinkedHashMap<>();
            for (Map.Entry<Holder<Attribute>, AttributeModifier> en : g.mods.entries()) {
                byAttr.computeIfAbsent(en.getKey(), k -> new ArrayList<>()).add(en.getValue());
            }
            for (Map.Entry<Holder<Attribute>, List<AttributeModifier>> en : byAttr.entrySet()) {
                readAttribute(g.id, en.getKey(), en.getValue(), descs, ctx, totals, affixLines, shares, range);
            }
            if (totals.size() + affixLines.size() == before) continue;
            if (!any) firstSlot = g.slotName;
            any = true;
            if (g.source != null) out.activate(g.source);
        }
        if (!any && range == null) return null;
        if (vanilla) out.activate("statscope:attributes");
        foldEnchantments(totals, ctx);
        Built rangeLine = null;
        if (range != null) {
            // the entity interaction range of the held item goes into the attack range (concept 14.3)
            totals.removeIf(b -> b.attr.is(Attributes.ENTITY_INTERACTION_RANGE) && range.groups.contains(b.entry.slotGroup()));
            rangeLine = rangeLine(range, descs, ctx);
            out.activate(RANGE_SOURCE);
        }
        // core stats of the template, then everything else as base stats
        Set<ResourceLocation> schools = Schools.of(ctx.rules());
        Set<Built> core = new LinkedHashSet<>();
        for (CoreStatSpec spec : ctx.rules().coreStats(ctx.template())) {
            if (spec.schools()) {
                core.addAll(schoolsCore(totals, core, schools));
                continue;
            }
            Built b = pickCore(stack, spec, totals, core, schools);
            if (b != null) core.add(b);
        }
        boolean rangeInCore = rangeLine != null && "melee".equals(ctx.template());
        if (rangeInCore) core.add(rangeLine);
        // attribute descriptions (phase 6): once per attribute, at its first line (core, then base, then affix)
        StatLines.Descriptions desc = new StatLines.Descriptions(style.attributeDescriptions(), Language.getInstance()::has);
        boolean firstCore = true;
        for (Built b : core) {
            addTotal(b, SectionId.CORE, !firstCore, style, ctx, out, desc, schools);
            firstCore = false;
        }
        if (rangeLine != null && !rangeInCore) addTotal(rangeLine, SectionId.BASE, false, style, ctx, out, desc, Set.of());
        for (Built b : totals) {
            if (!core.contains(b)) addTotal(b, SectionId.BASE, false, style, ctx, out, desc, schools);
        }
        // stat affixes in a fixed order (phase 6): those on core stat attributes first, then by attribute id
        List<String> coreOrder = new ArrayList<>();
        for (Built b : core) coreOrder.add(b.entry.attribute().toString());
        for (StatLines.AffixGroup g : StatLines.sortAffixes(affixLines, coreOrder)) {
            g.lines().forEach(out::add);
            describe(desc, g.nameKey(), SectionId.AFFIXES, null, style, out);
        }
        if (out.powerLevel() > 1) powerFactor(stack, out);
        return firstSlot;
    }

    private static void readAttribute(String group, Holder<Attribute> attr, List<AttributeModifier> mods, List<PartDesc> descs, DataContext ctx,
                                      List<Built> totals, List<StatLines.AffixGroup> affixLines, List<EnchantmentReader.Share> shares, @Nullable Range range) {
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
            List<AttributeModifier> children = new ArrayList<>();
            for (AttributeModifier m : mods) if (m != base) children.add(m);
            List<AttributePart> parts = new ArrayList<>();
            parts.add(new AttributePart(AttributePart.Kind.BASE, base.id(), Operation.ADD_VALUE, base.amount() + entityBase, null, false));
            for (AttributeModifier m : children) parts.add(part(m, descs));
            // damage per hit of enchantments (Sharpness) on top, not multiplied (Player.attack, measured in phase 3.5)
            double perHit = takeShares(attrId, group, shares, parts);
            double[] t = Totals.merged(entityBase, base.amount(), children, perHit);
            double amt = t[0], b = t[1];
            boolean merged = parts.size() > 1;
            MutableComponent text = a.toBaseComponent(amt, entityBase, merged, ctx.flag()).withStyle(merged ? ChatFormatting.GOLD : ChatFormatting.DARK_GREEN);
            AttributeEntry entry = entry(attrId, group, null, amt, parts);
            totals.add(new Built(attr, entry, text, a.toValueComponent(null, amt, ctx.flag()), b, entityBase, true));
            affixLinesFor(attr, group, parts, descs, ctx, affixLines, range, false);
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
            List<AttributePart> parts = new ArrayList<>();
            for (AttributeModifier m : list) parts.add(part(m, descs));
            if (en.getKey() == Operation.ADD_VALUE) sum += takeShares(attrId, group, shares, parts);
            if (sum == 0) continue;
            AttributeEntry entry = entry(attrId, group, en.getKey(), sum, parts);
            if (!entry.enchantOnly() && !entry.hasBase()) {
                // only affixes and gems (0.1.1, concept 15.1/15.2): no base line and no core stat slot, the affix group
                // shows it ("◆" with the sum of affix and gem, "◇" for a gem alone)
                affixLinesFor(attr, group, parts, descs, ctx, affixLines, range, true);
                continue;
            }
            MutableComponent text;
            if (list.size() == 1 && parts.size() == 1) {
                text = a.toComponent(list.get(0), ctx.flag());
            } else {
                text = a.toComponent(new AttributeModifier(AttributeUtil.FAKE_MERGED_ID, sum, en.getKey()), ctx.flag());
                text = text.withStyle(text.getStyle().withColor(a.getMergedStyle(sum > 0)));
            }
            totals.add(new Built(attr, entry, text, signedValue(a, en.getKey(), sum, ctx), en.getKey() == Operation.ADD_VALUE ? sum : 0, 0, false));
            affixLinesFor(attr, group, parts, descs, ctx, affixLines, range, false);
        }
    }

    /** Adds the enchantment damage shares of this attribute (only in the groups of the held item, once). */
    private static double takeShares(ResourceLocation attrId, String group, List<EnchantmentReader.Share> shares, List<AttributePart> parts) {
        if (!HELD.contains(group)) return 0;
        double sum = 0;
        for (java.util.Iterator<EnchantmentReader.Share> it = shares.iterator(); it.hasNext(); ) {
            EnchantmentReader.Share s = it.next();
            if (!s.attribute().equals(attrId)) continue;
            parts.add(new AttributePart(AttributePart.Kind.ENCHANT, ResourceLocation.fromNamespaceAndPath("statscope", "enchantment_damage"),
                Operation.ADD_VALUE, s.amount(), s.label(), false));
            sum += s.amount();
            it.remove();
        }
        return sum;
    }

    /**
     * An attribute that only enchantments give is a base value of its own (0.1.1; until 0.1.0 it stood only at the
     * enchantment, whose line now shows its number only with the info key). If the
     * item has the attribute anyway (Power: "+40% Ranged Damage" on the bow's "8 Ranged Damage"), the enchantment share
     * goes into that total: 8 × 1.4 = 11.2, like the game's value.
     */
    private static void foldEnchantments(List<Built> totals, DataContext ctx) {
        for (Built e : List.copyOf(totals)) {
            if (!e.entry.enchantOnly()) continue;
            Built target = null;
            for (Built t : totals) {
                if (t.attr.equals(e.attr) && !t.entry.enchantOnly() && covers(t.entry.slotGroup(), e.entry.slotGroup())
                    && (t.baseLine || t.entry.operation() == Operation.ADD_VALUE)) {
                    target = t;
                    break;
                }
            }
            // 0.1.1: the enchantment line has no number without the info key any more, so an attribute only enchantments give
            // stays a base value ("+17 Mining Efficiency", Ctrl: "+17 Efficiency III") instead of standing only at the enchantment
            if (target == null) continue;
            totals.remove(e);
            double total = target.entry.total();
            for (AttributePart p : e.entry.parts()) {
                total = Totals.fold(total, target.addBase, p.operation(), p.amount());
            }
            List<AttributePart> parts = new ArrayList<>(target.entry.parts());
            parts.addAll(e.entry.parts());
            Attribute a = target.attr.value();
            AttributeEntry entry = entry(target.entry.attribute(), target.entry.slotGroup(), target.entry.operation(), total, parts);
            MutableComponent text;
            Component value;
            if (target.baseLine) {
                text = a.toBaseComponent(total, target.entityBase, true, ctx.flag()).withStyle(ChatFormatting.GOLD);
                value = a.toValueComponent(null, total, ctx.flag());
            } else {
                text = a.toComponent(new AttributeModifier(AttributeUtil.FAKE_MERGED_ID, total, Operation.ADD_VALUE), ctx.flag());
                value = signedValue(a, Operation.ADD_VALUE, total, ctx);
            }
            totals.set(totals.indexOf(target), new Built(target.attr, entry, text, value, target.addBase, target.entityBase, target.baseLine));
        }
    }

    /** A modifier of group {@code inner} also counts where {@code outer} is shown ("hand" covers the main hand). */
    private static boolean covers(String outer, String inner) {
        if (outer.equals(inner) || outer.equals("any")) return true;
        if (outer.equals("hand")) return inner.equals("mainhand") || inner.equals("offhand");
        if (outer.equals("armor")) return Set.of("head", "chest", "legs", "feet", "body").contains(inner);
        return false;
    }

    // ------------------------------------------------------------------------------------------------ attack range

    @Nullable
    private static Range range(ItemStack stack, List<CompatProvider> providers, List<Group> groups, DataContext ctx) {
        CompatProvider.WeaponRange wr = null;
        Component weaponName = null;
        for (CompatProvider p : providers) {
            CompatProvider.WeaponRange w = p.weaponRange(stack);
            if (w != null) {
                wr = w;
                weaponName = p.itemKind(stack);
                break;
            }
        }
        if (wr == null || !wr.hasAttacks()) return null;
        Holder<Attribute> eir = Attributes.ENTITY_INTERACTION_RANGE;
        List<AttributeModifier> mods = new ArrayList<>();
        Set<String> held = new java.util.HashSet<>(HELD);
        for (Group g : groups) {
            if (!HELD.contains(g.id)) continue;
            for (AttributeModifier m : g.mods.get(eir)) if (m.amount() != 0) mods.add(m);
        }
        boolean inComponent = false;
        ItemAttributeModifiers comp = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (comp != null) for (ItemAttributeModifiers.Entry en : comp.modifiers()) if (en.attribute().is(eir)) inComponent = true;
        AttackRange.Result r = AttackRange.compute(ctx.player().getAttributeBaseValue(eir), mods, inComponent, wr.attackRange(), wr.rangeBonus());
        return new Range(r, held, List.copyOf(mods), weaponName);
    }

    /**
     * "3.25 Attack Range" with its own breakdown for the info key: base value, range bonus of the weapon, modifiers of
     * the item (affixes, gems) where they work; with a fixed range the note that range bonuses have no effect.
     */
    private static Built rangeLine(Range range, List<PartDesc> descs, DataContext ctx) {
        AttackRange.Result r = range.result;
        Style dim = Style.EMPTY.withColor(ctx.style().hybridColors().status());
        List<AttributePart> parts = new ArrayList<>();
        MutableComponent info = Component.empty();
        if (r.caseNo() == 2) {
            info.append(Component.translatable("statscope.range.fixed").withStyle(dim));
        } else {
            info.append(Component.translatable("statscope.breakdown", Component.literal(fmt(r.base())).withStyle(dim),
                Component.translatable("statscope.part.base").withStyle(dim)));
            if (r.bonus() != 0) {
                info.append(Component.literal(" · ").withStyle(dim)).append(Component.translatable("statscope.breakdown",
                    Component.literal(signed(r.bonus())).withStyle(dim),
                    (range.weaponName != null ? range.weaponName.copy() : Component.translatable("statscope.part.weapon")).withStyle(dim)));
            }
            for (AttributeModifier m : range.modifiers) {
                AttributePart p = part(m, descs);
                parts.add(p);
                Component label = switch (p.kind()) {
                    case AFFIX, ENCHANT -> p.label() != null ? Component.literal(p.label().getString()).withStyle(dim) : Component.translatable("statscope.part.affix").withStyle(dim);
                    case GEM -> Component.literal(p.label() != null ? p.label().getString() : "?").withStyle(Style.EMPTY.withColor(ctx.style().hybridColors().breakdownGem()));
                    default -> Component.translatable("statscope.part.item").withStyle(dim);
                };
                String v = m.operation() == Operation.ADD_VALUE ? signed(m.amount()) : com.drehverschluss.statscope.core.compare.Numbers.signedPercent(m.amount() * 100) + "%";
                info.append(Component.literal(" · ").withStyle(dim)).append(Component.translatable("statscope.breakdown", Component.literal(v).withStyle(dim), label));
            }
        }
        AttributeEntry entry = entry(ResourceLocation.fromNamespaceAndPath("statscope", "attack_range"), "mainhand", null, r.value(), parts);
        MutableComponent text = Component.literal(" ").append(Component.translatable("attribute.modifier.equals.0", fmt(r.value()),
            Component.translatable(ATTACK_RANGE_KEY))).withStyle(ChatFormatting.DARK_GREEN);
        return new Built(Attributes.ENTITY_INTERACTION_RANGE, entry, text, Component.literal(fmt(r.value())), r.value(), 0, true, info, ATTACK_RANGE_KEY);
    }

    private static String fmt(double v) {
        return ItemAttributeModifiers.ATTRIBUTE_MODIFIER_FORMAT.format(v);
    }

    private static String signed(double v) {
        return (v >= 0 ? "+" : "-") + fmt(Math.abs(v));
    }

    /** "+35%" / "-46%" / "+3" like NeoForge's plus/take lines. */
    private static Component signedValue(Attribute a, Operation op, double amount, DataContext ctx) {
        MutableComponent v = a.toValueComponent(op, Math.abs(amount), ctx.flag());
        return Component.literal(amount < 0 ? "-" : "+").append(v);
    }

    private static AttributeEntry entry(ResourceLocation attr, String group, @Nullable Operation op, double total, List<AttributePart> parts) {
        boolean improved = false, star = false;
        for (AttributePart p : parts) {
            if (p.kind() == AttributePart.Kind.AFFIX || p.kind() == AttributePart.Kind.GEM || p.kind() == AttributePart.Kind.ENCHANT) improved = true;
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

    /**
     * "◆ +9.5 Attack Damage" in the affix section, one line per affix modifier (concept 3.3).
     * <p>
     * {@code withGems} (0.1.1, concept 15.2): the attribute has no base line, so its gem modifiers show here too: the first
     * affix line carries the sum of affix and gems ("◆ +55.75% Crit Chance", with the info key "+31.3% Intricate · +24.45%
     * Flawed Gem of the Samurai"); without an affix the gems get a line of their own ("◇ +0.98% Spell Vampire").
     */
    private static void affixLinesFor(Holder<Attribute> attr, String group, List<AttributePart> parts, List<PartDesc> descs, DataContext ctx,
                                      List<StatLines.AffixGroup> out, @Nullable Range range, boolean withGems) {
        StyleDef.Bullets bullets = ctx.style().bullets();
        // with Better Combat data the entity interaction range of the held weapon is its attack range (HALT 1, phase 3.5)
        boolean asRange = range != null && attr.is(Attributes.ENTITY_INTERACTION_RANGE) && range.groups.contains(group);
        boolean noEffect = asRange && !range.result.modifiersWork();
        Attribute a = attr.value();
        Set<ResourceLocation> schools = Schools.of(ctx.rules());
        for (StatLines.GroupLine gl : StatLines.affixGroup(parts, withGems)) {
            AttributePart p = gl.lead();
            boolean gemOnly = gl.gemOnly();
            List<AttributePart> inLine = gl.parts();
            double amount = gl.amount();
            MutableComponent text = a.toComponent(new AttributeModifier(p.modifierId(), amount, p.operation()), ctx.flag());
            String nameKey = null;
            if (asRange) {
                nameKey = ATTACK_RANGE_KEY;
                // NeoForge's wording, only the name swapped (keeps the format of icon packs)
                String eirName = Component.translatable(a.getDescriptionId()).getString();
                String rangeName = Component.translatable(ATTACK_RANGE_KEY).getString();
                text = Component.literal(text.getString().replace(eirName, rangeName)).withStyle(text.getStyle());
            }
            String bullet = gemOnly ? bullets.gem() : p.star() ? bullets.affixStar() : bullets.affix();
            TextColor color0 = noEffect ? ctx.style().colors().dim() : ctx.style().colors().affix();
            Style color = Style.EMPTY.withColor(color0);
            Stat stat = stat(attr, nameKey, text, color0, signedValue(a, p.operation(), amount, ctx), p.star());
            // 0.1.3 (concept 16.2): a spell school can fold together with other schools of the same value
            if (!asRange) stat = foldable(stat, attr, p.operation().getSerializedName(), schools);
            String attrKey = attrKey(attr, p.operation(), nameKey);
            List<TooltipLine> lines = new ArrayList<>();
            String key = gemOnly ? "gem_stat:" + attrKey : "affix_stat:" + affixId(p.modifierId()) + "|" + attrKey;
            lines.add(TooltipLine.data(iconLine(bullet, color, stat), SectionId.AFFIXES, "statscope", gemOnly ? "data:gem_stat" : "data:affix_stat", Visibility.ALWAYS)
                .withPayload(stat.payload)
                .withIdent(new TooltipLine.Ident(key, "stat:" + attrKey, stat.payload.text())));
            if (noEffect) {
                lines.add(TooltipLine.data(Component.literal("   ").append(Component.translatable("statscope.range.no_effect")).withStyle(color),
                    SectionId.AFFIXES, "statscope", "data:affix_stat_no_effect", Visibility.ALWAYS)
                    .withPayload(new Payload.Paragraph("note", Component.translatable("statscope.range.no_effect").withStyle(color), false, null)));
            }
            if (inLine.size() > 1 || gemOnly) lines.add(partsLine(a, inLine, ctx));
            PartDesc d = gemOnly ? null : descOf(p, descs);
            if (d != null && d.info != null) {
                lines.add(TooltipLine.data(Component.literal("   ").append(d.info), SectionId.AFFIXES, "statscope", "data:affix_stat_info", Visibility.CTRL));
            }
            String sortAttr = asRange ? "statscope:attack_range" : attr.unwrapKey().map(k -> k.location().toString()).orElse("?");
            // gem lines sort like affix lines (by attribute), after the affixes of the same attribute
            out.add(new StatLines.AffixGroup(sortAttr, p.operation().ordinal(), gemOnly ? "~gem" : affixId(p.modifierId()),
                nameKey != null ? nameKey : a.getDescriptionId(), List.copyOf(lines)));
        }
    }

    /**
     * Info key under an affix group line made of several modifiers: "+31.3% Intricate · +24.45% Flawed Gem of the
     * Samurai" (gem names in the breakdown color).
     */
    private static TooltipLine partsLine(Attribute a, List<AttributePart> parts, DataContext ctx) {
        StyleDef style = ctx.style();
        Style dim = Style.EMPTY.withColor(style.hybridColors().status());
        MutableComponent l = Component.empty();
        boolean first = true;
        for (AttributePart p : parts) {
            MutableComponent v = a.toValueComponent(p.operation(), Math.abs(p.amount()), ctx.flag());
            Component value = Component.literal((p.amount() < 0 ? "-" : "+") + v.getString()).withStyle(dim);
            Component label = p.kind() == AttributePart.Kind.GEM
                ? Component.literal(p.label() != null ? p.label().getString() : "?").withStyle(Style.EMPTY.withColor(style.hybridColors().breakdownGem()))
                : (p.label() != null ? Component.literal(p.label().getString()) : Component.translatable("statscope.part.affix")).withStyle(dim);
            if (!first) l.append(Component.literal(" · ").withStyle(dim));
            first = false;
            l.append(Component.translatable("statscope.breakdown", value, label));
        }
        return TooltipLine.data(Component.literal("   " + style.bullets().breakdown()).withStyle(dim).append(l), SectionId.AFFIXES, "statscope",
            "data:affix_stat_breakdown", Visibility.CTRL).withPayload(new Payload.Paragraph("breakdown", l, false, null));
    }

    /** "minecraft:generic.attack_damage|add_value" (the attack range under its own key). */
    private static String attrKey(Holder<Attribute> attr, Operation op, @Nullable String nameKey) {
        String id = ATTACK_RANGE_KEY.equals(nameKey) ? "statscope:attack_range" : attr.unwrapKey().map(k -> k.location().toString()).orElse("?");
        return id + "|" + op.getSerializedName();
    }

    /** Affix id from an affix modifier id ({@code <ns>:<affix path>_modifier_<slot group>_<salt>}, concept 3.3). */
    static String affixId(ResourceLocation modifierId) {
        String s = modifierId.toString();
        int i = s.indexOf("_modifier_");
        return i > 0 ? s.substring(0, i) : s;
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
    private static void addTotal(Built b, SectionId section, boolean named, StyleDef style, DataContext ctx, DataOutput out, StatLines.Descriptions desc,
                                 Set<ResourceLocation> schools) {
        AttributeEntry e = b.entry;
        TextColor improved = e.improved() ? style.colors().improved() : null;
        Stat stat = stat(b.attr, b.nameKey, b.text, improved, b.value, e.star());
        if (section == SectionId.CORE && schools.contains(e.attribute())) {
            // a spell school (0.1.1): its own name and the shared one, so a view can fold schools of the same value together
            stat = withSchool(stat, b.attr);
        } else if (section == SectionId.BASE && b.nameKey == null) {
            // 0.1.3 (concept 16.2): also in the base values
            stat = foldable(stat, b.attr, e.operation() == null ? "merged" : e.operation().getSerializedName(), schools);
        }
        MutableComponent line = iconLine(style.bullets().base(), Style.EMPTY, stat);
        if (e.star()) line.append(Component.literal(" " + style.bullets().star()).withStyle(Style.EMPTY.withColor(style.hybridColors().star())));
        String key = "total:" + e.attribute() + "|" + (e.operation() == null ? "merged" : e.operation().getSerializedName());
        out.add(TooltipLine.data(line, section, "statscope", section == SectionId.CORE ? "data:core" : "data:base", Visibility.ALWAYS)
            .withAttribute(e).withPayload(stat.payload).withIdent(TooltipLine.Ident.of(key, stat.payload.text())));
        if (b.info != null) {
            Style dim = Style.EMPTY.withColor(style.hybridColors().status());
            MutableComponent l = Component.empty();
            if (named) l.append(Component.literal(Texts.stripIcon(Component.translatable(b.nameKey != null ? b.nameKey : b.attr.value().getDescriptionId()).getString()) + ": ").withStyle(dim));
            l.append(b.info);
            out.add(TooltipLine.data(Component.literal("   " + style.bullets().breakdown()).withStyle(dim).append(l), section, "statscope", "data:breakdown",
                Visibility.CTRL).withAttribute(e).withPayload(new Payload.Paragraph("breakdown", l, false, null)));
        } else if (e.parts().size() > 1 || e.improved()) {
            breakdown(b, section, named, style, ctx, out);
        }
        describe(desc, b.nameKey != null ? b.nameKey : b.attr.value().getDescriptionId(), section, e, style, out);
    }

    /** The school's own name and the shared one ("Fire", "Spell Power"; Healing Power has no shared name). */
    private static Stat withSchool(Stat stat, Holder<Attribute> attr) {
        String full = Component.translatable(attr.value().getDescriptionId()).getString();
        String own = Schools.shortName(full);
        String generic = Schools.genericName();
        Style st = stat.payload.text().getStyle();
        Component school = Component.literal(own != null ? own : Texts.stripIcon(full).strip()).withStyle(st);
        Component group = own != null && generic != null ? Component.literal(generic).withStyle(st) : null;
        return new Stat(stat.icon, stat.body, stat.payload.withSchool(school, group));
    }

    /**
     * A spell school line of the base values or the affix group (0.1.3, concept 16.2): school names plus what the view
     * needs to fold equal schools into one line (operation, place in the school list, icon of the shared name). Other
     * attributes stay as they are.
     */
    private static Stat foldable(Stat stat, Holder<Attribute> attr, String operation, Set<ResourceLocation> schools) {
        ResourceLocation id = attr.unwrapKey().map(k -> k.location()).orElse(null);
        if (id == null || !schools.contains(id)) return stat;
        Stat s = withSchool(stat, attr);
        return new Stat(s.icon, s.body, s.payload.withFold(new Payload.Fold(operation, Schools.order(schools, id), Schools.genericIcon())));
    }

    /**
     * With the info key a small line with the attribute's description under its first line (phase 6, concept 12): only if
     * the style wants it and {@code <description id>.desc} is translated (Attribute_Icons-Description_Collection, Apothic
     * Attributes); each description once per tooltip.
     */
    private static void describe(StatLines.Descriptions desc, String nameKey, SectionId section, @Nullable AttributeEntry entry, StyleDef style,
                                 DataOutput out) {
        String key = desc.take(nameKey);
        if (key == null) return;
        MutableComponent body = Component.translatable(key).withStyle(Style.EMPTY.withColor(style.hybridColors().status()));
        TooltipLine l = TooltipLine.data(Component.literal("   ").append(body), section, "statscope", "data:attribute_description", Visibility.CTRL)
            .withPayload(new Payload.Description(body, key));
        out.add(entry != null ? l.withAttribute(entry) : l);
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
            if (b.entry.operation() == null && p.kind() == AttributePart.Kind.BASE && p.modifierId().equals(a.getBaseId()) && first) {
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
                case ENCHANT -> Component.literal(p.label() != null ? p.label().getString() : "?").withStyle(dim);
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
        return stat(attr, null, text, override, value, star);
    }

    private static Stat stat(Holder<Attribute> attr, @Nullable String nameKey, Component text, @Nullable TextColor override, Component value, boolean star) {
        String s = text.getString();
        String nameString = Component.translatable(nameKey != null ? nameKey : attr.value().getDescriptionId()).getString();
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

    /**
     * Every spell school the item has, highest total first (0.1.1, concept 15.10); equal totals keep the order of the
     * schools, with the schools that can be folded together ("… Spell Power") before the others (Healing Power).
     */
    private static List<Built> schoolsCore(List<Built> totals, Set<Built> taken, Set<ResourceLocation> schools) {
        List<CorePick.Candidate> cands = candidates(totals);
        List<Built> out = new ArrayList<>();
        for (CorePick.Candidate c : CorePick.schools(cands, takenOf(cands, totals, taken), schools)) out.add(totals.get(c.index()));
        return out;
    }

    /** The base lines as plain data for {@link CorePick}. */
    private static List<CorePick.Candidate> candidates(List<Built> totals) {
        List<CorePick.Candidate> out = new ArrayList<>(totals.size());
        for (int i = 0; i < totals.size(); i++) {
            Built b = totals.get(i);
            boolean foldable = Schools.shortName(Component.translatable(b.attr.value().getDescriptionId()).getString()) != null;
            out.add(new CorePick.Candidate(b.entry.attribute(), b.entry.total(), foldable, i));
        }
        return out;
    }

    private static Set<CorePick.Candidate> takenOf(List<CorePick.Candidate> cands, List<Built> totals, Set<Built> taken) {
        Set<CorePick.Candidate> out = new java.util.HashSet<>();
        for (CorePick.Candidate c : cands) if (taken.contains(totals.get(c.index()))) out.add(c);
        return out;
    }

    @Nullable
    private static Built pickCore(ItemStack stack, CoreStatSpec spec, List<Built> totals, Set<Built> taken, Set<ResourceLocation> schools) {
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
        // MAX compares only candidates of one kind: spell schools, or the others (0.1.1)
        List<CorePick.Candidate> cands = candidates(totals);
        CorePick.Candidate c = CorePick.pick(spec, cands, takenOf(cands, totals, taken), schools);
        return c == null ? null : totals.get(c.index());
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
