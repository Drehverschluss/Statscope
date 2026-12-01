package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.core.classify.LineClassifier;
import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.data.DataContext;
import com.drehverschluss.statscope.core.data.DataOutput;
import com.drehverschluss.statscope.core.model.DropReason;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.rules.RuleSet;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.text.ItemKind;
import com.drehverschluss.statscope.core.text.Texts;
import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;

/** Builds the model of one tooltip: data lines first (integrations, attributes, type line), then every original line. */
public final class TooltipBuilder {
    /** Data source of the durability bar: Durability Tooltip's line is then replaced. */
    public static final String DURABILITY_SOURCE = "statscope:durability";

    private TooltipBuilder() {}

    /**
     * @param elements the GatherComponents list (index 0 = name, not classified)
     * @param skips    attribute skips of other mods if Statscope took the attribute section over, else null
     */
    public static TooltipModel build(ItemStack stack, EquipmentDetector.Equipment eq, List<Either<FormattedText, TooltipComponent>> elements,
                                     @Nullable AttributeReader.Skips skips, Player player, TooltipFlag flag, boolean alt, boolean ctrl, StyleDef style) {
        RuleSet rules = RulesLoader.rules();
        DataContext ctx = new DataContext(player, Item.TooltipContext.of(player.level()), flag, alt, ctrl, style, rules, eq.template());
        DataOutput out = new DataOutput();
        List<CompatProvider> providers = CompatManager.active();
        for (CompatProvider p : providers) p.contribute(stack, ctx, out);
        EnchantmentReader.Result ench = EnchantmentReader.read(stack, providers, ctx, out);
        Component slotName = AttributeReader.read(stack, skips != null ? skips : AttributeReader.Skips.NONE, skips != null, providers, ctx, out, ench);
        if (slotName == null && stack.getItem() instanceof ArmorItem armor) slotName = AttributeReader.slotName(EquipmentSlotGroup.bySlot(armor.getEquipmentSlot()));
        durability(stack, out);

        // original lines
        List<Either<FormattedText, TooltipComponent>> rest = elements.subList(1, elements.size());
        List<LineClassifier.Assignment> assigned = new LineClassifier(rules).classify(rest, new LineClassifier.Context(eq.template(), out.activeSources()));
        Set<String> usedRules = new HashSet<>();
        List<TooltipLine> original = new ArrayList<>(assigned.size());
        String rangeName = out.activeSources().contains(AttributeReader.RANGE_SOURCE)
            ? Texts.stripIcon(Component.translatable(AttributeReader.ATTACK_RANGE_KEY).getString()).strip() : null;
        for (LineClassifier.Assignment a : assigned) {
            DropReason drop = a.drop();
            String rule = a.ruleId();
            // Icon Leading Tooltip rewrites Better Combat's range line with the name as plain text (icon packs), so the key
            // rule does not see Better Combat's key; Statscope's own attack range replaces it all the same
            if (drop == null && rangeName != null && "attribute_base_value".equals(rule) && rest.get(a.index()).left().isPresent()
                && Texts.stripIcon(rest.get(a.index()).left().get().getString()).strip().endsWith(" " + rangeName)) {
                drop = DropReason.REPLACED;
                rule = "bettercombat_attack_range";
            }
            if (drop == null || drop == DropReason.REPLACED) usedRules.add(rule);
            original.add(new TooltipLine(rest.get(a.index()), a.section(), a.origin(), a.source(), rule, a.visibility(), a.index() + 1,
                null, a.join(), a.order(), drop, null));
        }

        List<TooltipLine> lines = new ArrayList<>();
        TooltipLine type = typeLine(stack, eq, out, usedRules, slotName, providers, style, ctrl);
        if (type != null) lines.add(type);
        lines.addAll(out.lines());
        lines.addAll(original);
        return new TooltipModel(eq.template(), List.copyOf(lines), out.isPlayerDependent(), skips != null);
    }

    /**
     * Head of the type line (concept 3, 3.4): "Legendary ★★★★★ · Main Hand". The tier comes from RarityCore (only if
     * RarityCore would have written its own line), the item kind (style {@code rarity.item_kind}) from the integrations
     * (Better Combat category, Apotheosis category) or the template/slot, the slot from the attributes. Joined lines like
     * "Two-Handed" are appended by the view.
     * <p>
     * Phase 6.5: the tier with its stars (and the item kind) is its own part, so the view can put it into the head of the
     * tooltip ("rarity in the head"); the rest stays in the type line. In the plain text (text view, dump) both stand
     * in one line as before, tier first.
     */
    @Nullable
    private static TooltipLine typeLine(ItemStack stack, EquipmentDetector.Equipment eq, DataOutput out, Set<String> usedRules,
                                        @Nullable Component slotName, List<CompatProvider> providers, StyleDef style, boolean ctrl) {
        DataOutput.Rarity rarity = out.rarity();
        if (rarity != null && rarity.requiresRule() != null && !usedRules.contains(rarity.requiresRule())) rarity = null;
        Component kind = style.rarity().itemKind() ? itemKind(stack, eq, providers, slotName) : null;
        if (!style.typeLine().slot()) slotName = null; // a heading names the slot (style type_line.slot, phase 5)
        if (kind != null && slotName != null && kind.getString().strip().equalsIgnoreCase(slotName.getString().strip())) slotName = null;
        // armor named by its slot ("Chest Armor") does not repeat the slot ("· Chest")
        if (kind != null && kind.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
            && tc.getKey().startsWith(ItemKind.PREFIX + "armor.")) slotName = null;
        // tier part: "Legendary Claymore" (kind only if the style wants it)
        MutableComponent tier = Component.empty();
        boolean anyTier = false;
        if (rarity != null) {
            tier.append(style.rarity().brackets() ? rarity.name() : Texts.stripBrackets(rarity.name()));
            anyTier = true;
        }
        if (kind != null) {
            if (anyTier) tier.append(" ");
            tier.append(kind);
            anyTier = true;
        }
        // rest: "Main Hand · <parts of other mods>"
        MutableComponent rest = Component.empty();
        boolean anyRest = false;
        if (slotName != null) {
            rest.append(slotName);
            anyRest = true;
        }
        for (DataOutput.TypePart p : out.typeParts()) {
            if (p.requiresRule() != null && !usedRules.contains(p.requiresRule())) continue;
            if (anyRest) rest.append(" · ");
            rest.append(p.part());
            anyRest = true;
        }
        // the roll rarity as a word behind the tier (style apotheosis_rarity_word, 0.1.1): "Legendary ★★★★★ · Mythic"
        Component word = rarityWord(stack, providers, style, ctrl);
        if (!anyTier && !anyRest && word == null) return null;
        TextColor color = rarity != null ? TextColor.fromRgb(rarity.color()) : style.hybridColors().type();
        Component stars = rarity != null ? rarity.stars() : null;
        MutableComponent tierPart = null;
        boolean tierOnlyWord = !anyTier && word != null;
        if (anyTier) {
            tierPart = Component.empty().append(Component.empty().append(tier).withStyle(Style.EMPTY.withColor(color)));
            if (stars != null) tierPart.append(" ").append(stars);
            if (word != null) tierPart.append(Component.literal(" · ").withStyle(Style.EMPTY.withColor(style.hybridColors().status()))).append(word);
        } else if (word != null) {
            tierPart = Component.empty().append(word);
            anyTier = true;
        }
        MutableComponent restPart = anyRest ? Component.empty().append(rest).withStyle(Style.EMPTY.withColor(color)) : null;
        MutableComponent restStatus = anyRest ? Component.empty().append(rest).withStyle(Style.EMPTY.withColor(style.hybridColors().status())) : null;
        // plain text and the older fields: "Legendary ★★★★★ · Main Hand"
        MutableComponent text = Component.empty();
        if (tierPart != null) text.append(tierPart);
        if (restPart != null) {
            if (tierPart != null) text.append(Component.literal(" · ").withStyle(Style.EMPTY.withColor(color)));
            text.append(restPart);
        }
        MutableComponent colored = tierOnlyWord ? Component.empty().append(word)
            : anyTier ? Component.empty().append(tier).withStyle(Style.EMPTY.withColor(color)) : restPart;
        return TooltipLine.data(text, SectionId.TYPE, "statscope", "data:type", Visibility.ALWAYS)
            .withPayload(new Payload.Type(colored, stars, rarity != null ? color : null, tierPart, restPart, restStatus, slotName != null));
    }

    /**
     * The roll rarity as a word (concept 3.2, 0.1.1): style field {@code apotheosis_rarity_word} "never" (default), "ctrl"
     * (only with the info key) or "always"; the first integration that knows one answers (Apotheosis).
     */
    @Nullable
    static Component rarityWord(ItemStack stack, List<CompatProvider> providers, StyleDef style, boolean ctrl) {
        String mode = style.apotheosisRarityWord();
        if (!("always".equals(mode) || "ctrl".equals(mode) && ctrl)) return null;
        for (CompatProvider p : providers) {
            Component w = p.rarityWord(stack);
            if (w != null) return w;
        }
        return null;
    }

    /**
     * Item kind (concept 3.4): first answer of the integrations (Better Combat with Statscope's keys, then Apotheosis'
     * category), else the template ({@code statscope.item_kind.template.<template>}, armor by slot).
     */
    @Nullable
    private static Component itemKind(ItemStack stack, EquipmentDetector.Equipment eq, List<CompatProvider> providers, @Nullable Component slotName) {
        List<java.util.function.Supplier<Component>> sources = new ArrayList<>();
        for (CompatProvider p : providers) sources.add(() -> p.itemKind(stack));
        String armorSlot = stack.getItem() instanceof ArmorItem armor ? armor.getEquipmentSlot().getName().toLowerCase(Locale.ROOT) : null;
        return ItemKind.resolve(sources, eq.template(), armorSlot, slotName, Language.getInstance()::has);
    }

    /** Durability for the bar in the footer ("2031 / 2031"); unbreakable items have none. */
    private static void durability(ItemStack stack, DataOutput out) {
        if (!stack.isDamageableItem()) return;
        int max = stack.getMaxDamage();
        int cur = Math.max(0, max - stack.getDamageValue());
        out.add(TooltipLine.data(Component.translatable("statscope.durability", cur, max), SectionId.FOOTER, "statscope", "data:durability",
            Visibility.ALWAYS).withOrder(-10).withPayload(new Payload.Durability(cur, max)));
        out.activate(DURABILITY_SOURCE);
    }
}
