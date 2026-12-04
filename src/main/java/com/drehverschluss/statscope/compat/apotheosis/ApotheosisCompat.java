package com.drehverschluss.statscope.compat.apotheosis;

import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.data.DataContext;
import com.drehverschluss.statscope.core.data.DataOutput;
import com.drehverschluss.statscope.core.model.AttributePart;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.text.Texts;
import dev.shadowsoffire.apotheosis.Apoth;
import dev.shadowsoffire.apotheosis.affix.Affix;
import dev.shadowsoffire.apotheosis.affix.AffixHelper;
import dev.shadowsoffire.apotheosis.affix.AffixInstance;
import dev.shadowsoffire.apotheosis.affix.AffixRegistry;
import dev.shadowsoffire.apotheosis.loot.LootCategory;
import dev.shadowsoffire.apotheosis.socket.SocketHelper;
import dev.shadowsoffire.apotheosis.socket.gem.GemInstance;
import dev.shadowsoffire.placebo.codec.CodecMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.neoforge.event.enchanting.GetEnchantmentLevelEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.common.util.AttributeTooltipContext;
import org.jetbrains.annotations.Nullable;

/**
 * Apotheosis (concept 4.1): category, affixes, gems, sockets and the durability bonus from the item data. Stat affixes
 * become their own lines in the attribute reader; effect, resistance and legendary affixes come from
 * {@code getDescription} here, sorted by codec type first, then by affix_type (rule file). The text lines they replace
 * are dropped through the outer keys ({@code replaced_by}); Stoneforming and Malice stay as they are and are placed by
 * the key rules.
 * <p>
 * Info key: a compact line per affix with name, value ranges (the {@code affix_bounds} arguments of
 * {@code getAugmentingText}, without the repeated description and without the value of an unworn item) and roll.
 * Abilities key: the explanation of the mob effect in an effect line ({@code effect.<ns>.<path>.description}, e.g. from
 * JEED), only if that translation exists.
 */
public final class ApotheosisCompat implements CompatProvider {
    public static final String SOURCE = "apotheosis:affixes";
    public static final String SOCKETS = "apotheosis:sockets";
    public static final String DURABILITY = "apotheosis:durability_bonus";
    private static final String STONEFORMING_MARKER = "APOTH_STONEFORMING_MARKER";

    @Override
    public String id() {
        return "apotheosis";
    }

    @Nullable
    @Override
    public String category(ItemStack stack) {
        LootCategory cat = lootCategory(stack);
        return cat == null ? null : cat.getKey().toString();
    }

    @Nullable
    @Override
    public Component itemKind(ItemStack stack) {
        LootCategory cat = lootCategory(stack);
        return cat == null ? null : Component.translatable(cat.getDescId());
    }

    @Nullable
    private static LootCategory lootCategory(ItemStack stack) {
        LootCategory cat;
        try {
            cat = LootCategory.forItem(stack);
        } catch (UnsupportedOperationException e) {
            return null; // categories not built yet (e.g. before the first world is loaded)
        }
        return cat == null || cat.isNone() ? null : cat;
    }

    @Override
    public void describeModifiers(ItemStack stack, StyleDef style, ModifierSink sink) {
        AttributeTooltipContext ctx = clientContext();
        AffixHelper.streamAffixes(stack).forEach(inst -> {
            ResourceLocation id = inst.affix().getId();
            sink.part(AttributePart.Kind.AFFIX, id + "_modifier_", inst.getName(true), inst.level() > 1.0F, info(inst, ctx, style, true));
        });
        SocketHelper.getGems(stack).streamValidGems().forEach(g -> sink.part(AttributePart.Kind.GEM, g.gem().getId() + "_modifier_",
            g.gemStack().getHoverName(), false, null));
    }

    /**
     * Levels that gems and affixes add (Endersurge: +2 on every enchantment of the item). Each source runs alone through
     * NeoForge's {@code GetEnchantmentLevelEvent} on a copy of the item's own levels, the difference is its share.
     */
    @Override
    public void enchantmentLevels(ItemStack stack, HolderLookup.RegistryLookup<Enchantment> lookup, LevelSink sink) {
        ItemEnchantments own = stack.getEnchantments();
        SocketHelper.getGems(stack).streamValidGems().forEach(g -> diff(stack, lookup, own, g::getEnchantmentLevels, g.gemStack().getHoverName(), sink));
        AffixHelper.streamAffixes(stack).forEach(inst -> diff(stack, lookup, own, inst::getEnchantmentLevels, inst.getName(true), sink));
    }

    private static void diff(ItemStack stack, HolderLookup.RegistryLookup<Enchantment> lookup, ItemEnchantments own,
                             Consumer<GetEnchantmentLevelEvent> source, Component name, LevelSink sink) {
        ItemEnchantments.Mutable m = new ItemEnchantments.Mutable(own);
        source.accept(new GetEnchantmentLevelEvent(stack, m, null, lookup));
        for (Holder<Enchantment> h : m.keySet()) {
            int added = m.getLevel(h) - own.getLevel(h);
            if (added != 0) sink.level(h, added, name);
        }
    }

    /** "Mythic" in its color: the Apotheosis rarity of the item (style field apotheosis_rarity_word, 0.1.1). */
    @Nullable
    @Override
    public Component rarityWord(ItemStack stack) {
        var holder = AffixHelper.getRarity(stack);
        return holder.isBound() ? holder.get().toComponent() : null;
    }

    /** Apotheosis compares on its own key (left Shift by default) when its config allows it (concept 4.1). */
    @Nullable
    @Override
    public String compareConflict(String ourKey) {
        if (!dev.shadowsoffire.apotheosis.AdventureConfig.enableEquipmentCompare) return null;
        var key = dev.shadowsoffire.apotheosis.client.AdventureKeys.COMPARE_EQUIPMENT;
        if (key.isUnbound() || !key.saveString().equals(ourKey)) return null;
        return "Apotheosis' equipment comparison uses the same key (" + ourKey + "), so two comparisons show. Unbind '"
            + Component.translatable(key.getName()).getString() + "' or set \"Enable Equipment Comparisons\" to false in config/apotheosis/apotheosis.cfg.";
    }

    @Override
    public void exemptSkippedIds(ItemStack stack, Consumer<ResourceLocation> out) {
        SocketHelper.getGems(stack).streamValidGems().forEach(g -> g.skipModifierIds(out));
    }

    @Override
    public void contribute(ItemStack stack, DataContext ctx, DataOutput out) {
        AttributeTooltipContext actx = AttributeTooltipContext.of(ctx.player(), ctx.tooltipContext(), ctx.flag());
        StyleDef style = ctx.style();
        affixes(stack, ctx, actx, style, out);
        if (style.sockets().fromData()) sockets(stack, actx, style, out);
        Float bonus = stack.get(Apoth.Components.DURABILITY_BONUS);
        if (bonus != null && bonus > 0) {
            // same number as Apotheosis' own line, own wording for the footer
            out.add(TooltipLine.data(Component.translatable("statscope.durability.ignores", Math.round(100F * bonus))
                .withStyle(ChatFormatting.YELLOW), SectionId.FOOTER, "apotheosis", "data:durability_bonus", Visibility.ALWAYS).withOrder(20)
                .withIdent(TooltipLine.Ident.of("durability_bonus", null, Math.round(100F * bonus))));
            out.activate(DURABILITY);
        }
    }

    private void affixes(ItemStack stack, DataContext ctx, AttributeTooltipContext actx, StyleDef style, DataOutput out) {
        List<AffixInstance> affixes = new ArrayList<>(AffixHelper.streamAffixes(stack).toList());
        if (affixes.isEmpty()) return;
        out.activate(SOURCE);
        affixes.sort(Comparator.<AffixInstance>comparingInt(i -> i.getAffix().definition().type().ordinal()).thenComparing(i -> i.affix().getId()));
        List<TooltipLine> stoneforming = new ArrayList<>();
        for (AffixInstance inst : affixes) {
            MutableComponent desc = inst.getDescription(actx);
            if (desc.getContents() == PlainTextContents.EMPTY && desc.getSiblings().isEmpty()) continue; // stat affixes: attribute lines
            Affix affix = inst.getAffix();
            String affixKey = "affix:" + inst.affix().getId();
            SectionId section = ctx.rules().affixSection(codecId(affix), affix.definition().type().getSerializedName());
            if (section == null) section = SectionId.EFFECTS;
            boolean star = inst.level() > 1.0F;
            TextColor nameColor = style.colors().legendaryName();
            if (STONEFORMING_MARKER.equals(desc.getString())) {
                // Apotheosis draws its own Stoneforming component (kept by a class rule); add the name above it
                Component name = inst.getName(true).copy().withStyle(Style.EMPTY.withColor(nameColor));
                stoneforming.add(TooltipLine.data(name, SectionId.LEGENDARY, "apotheosis", "data:affix_name", Visibility.ALWAYS)
                    .withPayload(new Payload.Paragraph("legendary_name", name, star, null)).withIdent(TooltipLine.Ident.of(affixKey, inst.getName(true))));
                stoneforming.add(TooltipLine.data(info(inst, actx, style, false), SectionId.LEGENDARY, "apotheosis", "data:affix_info", Visibility.CTRL));
                continue;
            }
            String effectKey = Texts.effectKey(desc);
            if (section == SectionId.LEGENDARY) {
                Component name = inst.getName(true).copy().withStyle(Style.EMPTY.withColor(nameColor));
                out.add(TooltipLine.data(name.copy().append(star ? Component.literal(" " + style.bullets().star()) : Component.empty()), section,
                    "apotheosis", "data:affix_name", Visibility.ALWAYS).withPayload(new Payload.Paragraph("legendary_name", name, star, null)).withIdent(TooltipLine.Ident.of(affixKey, inst.getName(true))));
                Component body = desc.getStyle().getColor() == null ? desc.copy().withStyle(Style.EMPTY.withColor(style.hybridColors().legendaryText())) : desc;
                out.add(TooltipLine.data(Component.literal("  ").append(body), section, "apotheosis", "data:affix", Visibility.ALWAYS)
                    .withPayload(new Payload.Paragraph("legendary_text", body, false, effectKey)).withIdent(TooltipLine.Ident.of(affixKey + "#text", inst.getName(true))));
                out.add(TooltipLine.data(info(inst, actx, style, false), section, "apotheosis", "data:affix_info", Visibility.CTRL));
            } else {
                boolean resistance = section == SectionId.RESISTANCES;
                String bullet = resistance ? style.bullets().resistance() : star ? style.bullets().effectStar() : style.bullets().effect();
                Component body = desc.copy().withStyle(Style.EMPTY.withColor(resistance ? style.hybridColors().resistance() : style.hybridColors().effect()));
                out.add(TooltipLine.data(Component.literal(bullet).append(body), section, "apotheosis", "data:affix", Visibility.ALWAYS)
                    .withPayload(new Payload.Paragraph(resistance ? "resistance" : "effect", body, star, effectKey)).withIdent(TooltipLine.Ident.of(affixKey, inst.getName(true))));
                out.add(TooltipLine.data(info(inst, actx, style, true), section, "apotheosis", "data:affix_info", Visibility.CTRL));
            }
            explanation(effectKey, section, style, out);
        }
        stoneforming.forEach(out::add);
    }

    /** "Speed: Increases movement speed." with the abilities key, only if the explanation is translated (JEED keys). */
    private static void explanation(@Nullable String effectKey, SectionId section, StyleDef style, DataOutput out) {
        if (effectKey == null) return;
        String key = effectKey + ".description";
        if (!Language.getInstance().has(key)) return;
        Component c = Component.translatable("statscope.explanation", Component.translatable(effectKey), Component.translatable(key))
            .withStyle(Style.EMPTY.withColor(style.colors().dim()));
        out.add(TooltipLine.data(c, section, "apotheosis", "data:effect_explanation", Visibility.ALT)
            .withPayload(new Payload.Paragraph("explanation", c, false, effectKey)));
    }

    /**
     * Filled sockets with gem picture and name, all empty ones in one line (style "sockets.display": "compact").
     * <p>
     * 0.1.1 (concept 15.3/15.4): the socket line names the gem in the color of its purity; the values stand in the affix
     * group (attribute lines). With the info key the bonus with its effective value: Afterwear scales gem modifiers too
     * ("+24.45% Crit Chance · nominal +25% · wear ×0.98"). A gem bonus without an attribute (effects, durability,
     * enchantment levels) becomes an effect line of its own ("◇"), so it is not lost with the name in the socket.
     */
    private static void sockets(ItemStack stack, AttributeTooltipContext actx, StyleDef style, DataOutput out) {
        int sockets = SocketHelper.getSockets(stack);
        if (sockets <= 0) return;
        // the modifiers of every slot, Curios included (0.1.2: gems on jewelry come through Curios, not forEachModifier)
        com.drehverschluss.statscope.client.ModifierAmounts mods = com.drehverschluss.statscope.client.ModifierAmounts.of(stack,
            com.drehverschluss.statscope.client.CompatManager.active(), actx.player());
        int empty = 0;
        java.util.Map<String, Integer> seen = new java.util.HashMap<>();
        for (GemInstance g : SocketHelper.getGems(stack)) {
            if (!g.isValid()) {
                empty++;
                continue;
            }
            Component bonus = g.getSocketBonusTooltip(actx);
            Component name = g.gemStack().getHoverName();
            String gemId = g.gem().getId().toString();
            int n = seen.merge(gemId, 1, Integer::sum);
            String suffix = n > 1 ? "#" + n : "";
            out.add(TooltipLine.data(Component.literal(style.bullets().socketFilled() + " ").append(name), SectionId.SOCKETS, "apotheosis",
                "data:socket", Visibility.ALWAYS).withPayload(new Payload.Gem(g.gemStack(), bonus, name)).withIdent(TooltipLine.Ident.of("gem:" + gemId + suffix, name)));
            // info key: the bonus with its effective value
            String socketPrefix = g.gem().getId() + "_modifier_" + g.category().getSlots().id().toShortLanguageKey() + "_" + g.slot();
            Component info = mods.socketInfo(socketPrefix, bonus, actx.flag(), style);
            Style dim = Style.EMPTY.withColor(style.hybridColors().status());
            out.add(TooltipLine.data(Component.literal("   ").append(Component.empty().append(info).withStyle(dim)), SectionId.SOCKETS, "apotheosis",
                "data:socket_info", Visibility.CTRL).withPayload(new Payload.Paragraph("socket_info", Component.empty().append(info).withStyle(dim), false, null)));
            // a bonus without an attribute: an effect line in the affix group
            if (mods.gemNeedsEffectLine(gemId, bonus)) {
                Component body = Component.empty().append(bonus).withStyle(Style.EMPTY.withColor(style.hybridColors().effect()));
                out.add(TooltipLine.data(Component.literal(style.bullets().gemEffect()).append(body), SectionId.EFFECTS, "apotheosis", "data:gem_effect",
                    Visibility.ALWAYS).withPayload(new Payload.Paragraph("gem_effect", body, false, Texts.effectKey(bonus)))
                    .withIdent(TooltipLine.Ident.of("gem_effect:" + gemId + suffix, name)));
                out.add(TooltipLine.data(Component.literal("   ").append(Component.empty().append(name)), SectionId.EFFECTS, "apotheosis",
                    "data:gem_effect_info", Visibility.CTRL).withPayload(new Payload.Paragraph("gem_effect_info", Component.empty().append(name), false, null)));
            }
        }
        if (empty > 0) {
            MutableComponent c = Component.empty();
            for (int i = 0; i < empty; i++) c.append(style.bullets().socketEmpty() + " ");
            c.append(Component.translatable(empty == 1 ? "statscope.sockets.empty.one" : "statscope.sockets.empty", empty));
            out.add(TooltipLine.data(c.withStyle(Style.EMPTY.withColor(style.colors().dim())), SectionId.SOCKETS, "apotheosis", "data:socket_empty",
                Visibility.ALWAYS).withPayload(new Payload.EmptySockets(empty)).withIdent(TooltipLine.Ident.of("sockets_empty", null, empty)));
        }
        out.activate(SOCKETS);
    }

    /**
     * Compact info line: "Violent · 5–8 · Roll 150%, above maximum" (name optional, ranges from the affix bounds,
     * "above maximum" in the star color).
     */
    private static Component info(AffixInstance inst, AttributeTooltipContext ctx, StyleDef style, boolean withName) {
        TextColor dim = style.hybridColors().status();
        MutableComponent c = Component.empty();
        boolean any = false;
        if (withName) {
            c.append(Component.empty().append(inst.getName(true)).withStyle(Style.EMPTY.withColor(dim)));
            any = true;
        }
        for (Component r : Texts.ranges(inst.getAugmentingText(ctx))) {
            if (any) c.append(Component.literal(" · ").withStyle(Style.EMPTY.withColor(dim)));
            c.append(r.copy().withStyle(Style.EMPTY.withColor(dim)));
            any = true;
        }
        if (any) c.append(Component.literal(" · ").withStyle(Style.EMPTY.withColor(dim)));
        int roll = Math.round(inst.level() * 100);
        c.append(Component.translatable("statscope.affix.roll", roll).withStyle(Style.EMPTY.withColor(dim)));
        if (inst.level() > 1.0F) {
            c.append(Component.literal(", ").withStyle(Style.EMPTY.withColor(dim)));
            c.append(Component.translatable("statscope.affix.above_max").withStyle(Style.EMPTY.withColor(style.hybridColors().star())));
        }
        return c;
    }

    @Nullable
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static String codecId(Affix affix) {
        if (AffixRegistry.INSTANCE.elementCodec() instanceof CodecMap map) {
            ResourceLocation key = map.getKey(affix.getCodec());
            return key == null ? null : key.toString();
        }
        return null;
    }

    private static AttributeTooltipContext clientContext() {
        Minecraft mc = Minecraft.getInstance();
        return AttributeTooltipContext.of(mc.player, Item.TooltipContext.of(mc.level), TooltipFlag.Default.NORMAL);
    }
}
