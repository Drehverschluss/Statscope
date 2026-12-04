package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.style.StyleDef;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import org.jetbrains.annotations.Nullable;

/**
 * Effective and nominal amounts of the attribute modifiers of an item (0.1.1, concept 15.3 and 15.8): the effective
 * amount is what {@code forEachModifier} gives (Afterwear scales the modifiers of a worn item there), the nominal one is
 * NeoForge's {@code getAttributeModifiers()} (item data and the modifier event, where Apotheosis adds gems and affixes)
 * before Afterwear. For enchantment effects the nominal value comes from the enchantment's data.
 * <p>
 * 0.1.2: also the modifiers an item gives outside the vanilla slot groups ({@link CompatProvider#attributeGroups}, i.e.
 * Curios slots of jewelry; Apotheosis' gems and affixes on curios come through Curios' modifier event, not through
 * {@code forEachModifier}). Afterwear only scales {@code forEachModifier}, so for those the nominal amount is the
 * effective one.
 */
public final class ModifierAmounts {
    /** One modifier: its attribute, the effective modifier and the nominal amount (NaN if unknown). */
    public record Entry(Holder<Attribute> attribute, AttributeModifier effective, double nominal) {}

    private final Map<ResourceLocation, Entry> byId;

    private ModifierAmounts(Map<ResourceLocation, Entry> byId) {
        this.byId = byId;
    }

    /** The modifiers of the item for the local player (vanilla slot groups and the active integrations' slots). */
    public static ModifierAmounts of(ItemStack stack) {
        return of(stack, CompatManager.active(), Minecraft.getInstance().player);
    }

    /**
     * The modifiers of the item: the vanilla slot groups, then the groups of the integrations (Curios) for this player.
     * Without a player only the vanilla slot groups.
     */
    public static ModifierAmounts of(ItemStack stack, List<CompatProvider> providers, @Nullable Player player) {
        List<Consumer<CompatProvider.GroupSink>> extra = new ArrayList<>();
        if (player != null) for (CompatProvider p : providers) extra.add(sink -> p.attributeGroups(stack, player, sink));
        return of(stack, extra);
    }

    /** The vanilla slot groups, then each source of further groups in order (tests use this without a player). */
    static ModifierAmounts of(ItemStack stack, List<Consumer<CompatProvider.GroupSink>> extra) {
        Map<ResourceLocation, Double> nominal = new LinkedHashMap<>();
        ItemAttributeModifiers all = stack.getAttributeModifiers();
        for (ItemAttributeModifiers.Entry en : all.modifiers()) nominal.putIfAbsent(en.modifier().id(), en.modifier().amount());
        Map<ResourceLocation, Entry> out = new LinkedHashMap<>();
        for (EquipmentSlotGroup g : EquipmentSlotGroup.values()) {
            stack.forEachModifier(g, (attr, mod) -> out.putIfAbsent(mod.id(), new Entry(attr, mod, nominal.getOrDefault(mod.id(), Double.NaN))));
        }
        for (Consumer<CompatProvider.GroupSink> source : extra) {
            // collected first: a source that fails half way adds nothing (the guarded integrations switch themselves off)
            Map<ResourceLocation, Entry> scratch = new LinkedHashMap<>();
            try {
                source.accept((id, name, mods, src) -> {
                    // the same modifier in several slots of one kind (two ring slots) counts once
                    for (Map.Entry<Holder<Attribute>, AttributeModifier> en : mods.entries()) {
                        AttributeModifier mod = en.getValue();
                        scratch.putIfAbsent(mod.id(), new Entry(en.getKey(), mod, mod.amount()));
                    }
                });
            } catch (RuntimeException e) {
                continue;
            }
            scratch.forEach(out::putIfAbsent);
        }
        return new ModifierAmounts(out);
    }

    /** The modifiers of this item, in item order. */
    public List<Entry> entries() {
        return List.copyOf(byId.values());
    }

    /** Some modifier id starts with this prefix. */
    public boolean any(String prefix) {
        for (ResourceLocation id : byId.keySet()) if (id.toString().startsWith(prefix)) return true;
        return false;
    }

    /** The modifiers whose id starts with this prefix, in item order. */
    public List<Entry> matching(String prefix) {
        List<Entry> out = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Entry> en : byId.entrySet()) if (en.getKey().toString().startsWith(prefix)) out.add(en.getValue());
        return out;
    }

    /**
     * "+24.45% Crit Chance · nominal +25% · wear ×0.98" for the modifiers with this prefix (the nominal part only if the
     * item is worn down), or null if there are none.
     */
    @Nullable
    public Component effective(String prefix, TooltipFlag flag, StyleDef style) {
        List<Entry> list = matching(prefix);
        if (list.isEmpty()) return null;
        MutableComponent c = Component.empty();
        MutableComponent nominal = Component.empty();
        boolean worn = false;
        double factor = Double.NaN;
        for (int i = 0; i < list.size(); i++) {
            Entry e = list.get(i);
            Attribute a = e.attribute().value();
            if (i > 0) {
                c.append(" · ");
                nominal.append(", ");
            }
            c.append(Component.literal(a.toComponent(e.effective(), flag).getString().strip()));
            nominal.append(signed(a, e.effective().operation(), Double.isNaN(e.nominal()) ? e.effective().amount() : e.nominal(), flag));
            if (!Double.isNaN(e.nominal()) && e.nominal() != 0) {
                double f = e.effective().amount() / e.nominal();
                if (Math.abs(f - 1) > 5e-4) worn = true;
                if (Double.isNaN(factor)) factor = f;
            }
        }
        if (worn) c.append(" · ").append(wear(nominal, factor));
        return c;
    }

    /**
     * A socketed gem needs an effect line of its own (concept 15.4): its bonus is not blank and none of the item's
     * modifiers comes from this gem ({@code <gem>_modifier_…}, Apotheosis' GemBonus.makeUniqueId), in any slot group or
     * integration slot.
     */
    public boolean gemNeedsEffectLine(String gemId, Component bonus) {
        return !any(gemId + "_modifier_") && !bonus.getString().isBlank();
    }

    /**
     * Info key text of a socket: the effective values of the gem's modifiers in this socket, or the gem's own bonus text
     * when it has none (effects, durability).
     */
    public Component socketInfo(String socketPrefix, Component bonus, TooltipFlag flag, StyleDef style) {
        Component c = effective(socketPrefix, flag, style);
        return c == null ? bonus : c;
    }

    /** "nominal +25% · wear ×0.98". */
    public static Component wear(Component nominal, double factor) {
        return Component.translatable("statscope.wear", nominal, String.format(Locale.ROOT, "%.2f", factor));
    }

    /** "+25%" / "+3" / "-0.5" like NeoForge's plus/take lines, without the name. */
    public static String signed(Attribute a, AttributeModifier.Operation op, double amount, TooltipFlag flag) {
        return (amount < 0 ? "-" : "+") + a.toValueComponent(op, Math.abs(amount), flag).getString();
    }

    /** Text of a style color for small info lines. */
    static Style dim(StyleDef style) {
        return Style.EMPTY.withColor(style.hybridColors().status());
    }
}
