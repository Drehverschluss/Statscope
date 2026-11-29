package com.drehverschluss.statscope.compat.curios;

import com.drehverschluss.statscope.core.data.CompatProvider;
import com.google.common.collect.Multimap;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.ISlotType;

/**
 * Curios: the attribute modifiers of a curio for each of its slots, the same way Curios builds its own "When worn as
 * ring:" lines ({@code CuriosApi.getItemStackSlots}, a {@link SlotContext} for index 0 and
 * {@code CuriosApi.getAttributeModifiers}). They go into Statscope's attribute model, so the core stat rule for jewelry
 * and the base stats work like for weapons; Curios' own text lines are then replaced ({@code replaced_by: curios:attributes}).
 */
public final class CuriosCompat implements CompatProvider {
    public static final String SOURCE = "curios:attributes";

    @Override
    public String id() {
        return "curios";
    }

    @Override
    public void attributeGroups(ItemStack stack, Player player, GroupSink sink) {
        Map<String, ISlotType> slots = CuriosApi.getItemStackSlots(stack, player);
        for (Map.Entry<String, ISlotType> en : slots.entrySet()) {
            String slot = en.getKey();
            SlotContext ctx = new SlotContext(slot, player, 0, false, true);
            Multimap<Holder<Attribute>, AttributeModifier> mods = CuriosApi.getAttributeModifiers(ctx, CuriosApi.getSlotId(ctx), stack);
            if (mods.isEmpty()) continue;
            String key = "curios.identifier." + slot;
            sink.group("curios:" + slot, Component.translatableWithFallback(key, capitalize(slot)), mods, SOURCE);
        }
    }

    /**
     * The curio slots the item fits and what is in them (Curios inventory; with Accessories and its compat layer the
     * Curios API serves the Accessories slots, e.g. two ring slots).
     */
    @Override
    public void equippedSlots(ItemStack hovered, Player player, SlotSink sink) {
        Map<String, ISlotType> slots = CuriosApi.getItemStackSlots(hovered, player);
        if (slots.isEmpty()) return;
        CuriosApi.getCuriosInventory(player).ifPresent(inv -> {
            for (String slot : slots.keySet()) {
                inv.getStacksHandler(slot).ifPresent(h -> {
                    Component name = Component.translatableWithFallback("curios.identifier." + slot, capitalize(slot));
                    for (int i = 0; i < h.getSlots(); i++) sink.slot(slot, i, name, h.getStacks().getStackInSlot(i));
                });
            }
        });
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1).replace('_', ' ');
    }
}
