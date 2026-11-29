package com.drehverschluss.statscope.compat.afterwear;

import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.data.DataContext;
import com.drehverschluss.statscope.core.data.DataOutput;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.Visibility;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

/**
 * Afterwear, data only (no compile dependency). Afterwear lowers the values of worn items inside
 * {@code forEachModifier} (the component stays as it is), so the attribute section already shows the worn values. With
 * the info key this adds the factor between the item's stored and its current value. The integrity line ("Worn (40%)")
 * itself is moved to the footer by a key rule.
 */
public final class AfterwearCompat implements CompatProvider {
    @Override
    public String id() {
        return "afterwear";
    }

    @Override
    public void contribute(ItemStack stack, DataContext ctx, DataOutput out) {
        if (!stack.isDamageableItem() || stack.getDamageValue() <= 0) return;
        ItemAttributeModifiers comp = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        for (ItemAttributeModifiers.Entry e : comp.modifiers()) {
            AttributeModifier stored = e.modifier();
            if (stored.amount() == 0) continue;
            double[] current = {Double.NaN};
            stack.forEachModifier(e.slot(), (attr, mod) -> {
                if (Double.isNaN(current[0]) && attr.equals(e.attribute()) && mod.id().equals(stored.id())) current[0] = mod.amount();
            });
            if (Double.isNaN(current[0])) continue;
            double factor = current[0] / stored.amount();
            if (Math.abs(factor - 1) < 0.0005) return;
            out.add(TooltipLine.data(Component.translatable("statscope.wear.factor", String.format(Locale.ROOT, "%.2f", factor)).withStyle(ChatFormatting.DARK_GRAY),
                SectionId.FOOTER, "afterwear", "data:wear_factor", Visibility.CTRL));
            return;
        }
    }
}
