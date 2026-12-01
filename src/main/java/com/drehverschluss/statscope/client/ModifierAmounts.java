package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.core.style.StyleDef;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import org.jetbrains.annotations.Nullable;

/**
 * Effective and nominal amounts of the attribute modifiers of an item (0.1.1, concept 15.3 and 15.8): the effective
 * amount is what {@code forEachModifier} gives (Afterwear scales the modifiers of a worn item there), the nominal one is
 * NeoForge's {@code getAttributeModifiers()} (item data and the modifier event, where Apotheosis adds gems and affixes)
 * before Afterwear. For enchantment effects the nominal value comes from the enchantment's data.
 */
public final class ModifierAmounts {
    /** One modifier: its attribute, the effective modifier and the nominal amount (NaN if unknown). */
    public record Entry(Holder<Attribute> attribute, AttributeModifier effective, double nominal) {}

    private final Map<ResourceLocation, Entry> byId;

    private ModifierAmounts(Map<ResourceLocation, Entry> byId) {
        this.byId = byId;
    }

    public static ModifierAmounts of(ItemStack stack) {
        Map<ResourceLocation, Double> nominal = new LinkedHashMap<>();
        ItemAttributeModifiers all = stack.getAttributeModifiers();
        for (ItemAttributeModifiers.Entry en : all.modifiers()) nominal.putIfAbsent(en.modifier().id(), en.modifier().amount());
        Map<ResourceLocation, Entry> out = new LinkedHashMap<>();
        for (EquipmentSlotGroup g : EquipmentSlotGroup.values()) {
            stack.forEachModifier(g, (attr, mod) -> out.putIfAbsent(mod.id(), new Entry(attr, mod, nominal.getOrDefault(mod.id(), Double.NaN))));
        }
        return new ModifierAmounts(out);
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
