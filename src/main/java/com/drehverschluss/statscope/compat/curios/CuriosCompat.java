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
import top.theillusivec4.curios.api.SlotResult;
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
        Map<String, ISlotType> slots = itemSlots(stack, player);
        for (Map.Entry<String, ISlotType> en : slots.entrySet()) {
            String slot = en.getKey();
            SlotContext ctx = new SlotContext(slot, player, 0, false, true);
            Multimap<Holder<Attribute>, AttributeModifier> mods;
            try {
                mods = CuriosApi.getAttributeModifiers(ctx, CuriosApi.getSlotId(ctx), stack);
            } catch (RuntimeException e) {
                // multiplayer with Accessories' compat layer: a Curios slot the client cannot map ("head") throws; skip
                // that slot instead of switching the whole integration off (phase 6, dedicated server)
                skipped(slot, e);
                continue;
            }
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
        Map<String, ISlotType> slots = itemSlots(hovered, player);
        if (slots.isEmpty()) return;
        CuriosApi.getCuriosInventory(player).ifPresent(inv -> {
            for (String slot : slots.keySet()) {
                try {
                    inv.getStacksHandler(slot).ifPresent(h -> {
                        Component name = Component.translatableWithFallback("curios.identifier." + slot, capitalize(slot));
                        for (int i = 0; i < h.getSlots(); i++) sink.slot(slot, i, name, h.getStacks().getStackInSlot(i));
                    });
                } catch (RuntimeException e) {
                    skipped(slot, e);
                }
            }
        });
    }

    /**
     * {@code CuriosApi.getItemStackSlots}. On a multiplayer client with Accessories' compat layer that call tests every
     * slot in one go, and a Curios slot that has no Accessories slot on the client ("head") throws for all of them. Then
     * the same test runs slot by slot (as the compat layer does it: a SlotContext without entity, marked as client side,
     * and the slot's validators) and only the slots that throw are left out.
     */
    private static Map<String, ISlotType> itemSlots(ItemStack stack, Player player) {
        try {
            return CuriosApi.getItemStackSlots(stack, player);
        } catch (RuntimeException e) {
            boolean client = player.level().isClientSide();
            Map<String, ISlotType> result = new java.util.LinkedHashMap<>();
            for (Map.Entry<String, ISlotType> en : CuriosApi.getSlots(client).entrySet()) {
                try {
                    SlotContext ctx = new SlotContext(en.getKey(), null, 0, false, true);
                    markClient(ctx, client);
                    if (CuriosApi.testCurioPredicates(en.getValue().getValidators(), new SlotResult(ctx, stack))) {
                        result.put(en.getKey(), en.getValue());
                    }
                } catch (RuntimeException slotError) {
                    skipped(en.getKey(), slotError);
                }
            }
            return result;
        }
    }

    private static java.lang.reflect.Method markClient;
    private static boolean markClientLooked;

    /** The compat layer's {@code isClient(boolean)} on SlotContext (added by its mixin); nothing without the layer. */
    private static void markClient(SlotContext ctx, boolean client) {
        if (!markClientLooked) {
            markClientLooked = true;
            try {
                markClient = SlotContext.class.getMethod("isClient", boolean.class);
            } catch (NoSuchMethodException e) {
                markClient = null;
            }
        }
        if (markClient == null) return;
        try {
            markClient.invoke(ctx, client);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final java.util.Set<String> SKIPPED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static void skipped(String slot, RuntimeException e) {
        if (SKIPPED.add(slot)) {
            com.drehverschluss.statscope.Statscope.LOGGER.info("Statscope: curio slot '{}' cannot be read here and is left out: {}", slot, e.toString());
        }
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1).replace('_', ' ');
    }
}
