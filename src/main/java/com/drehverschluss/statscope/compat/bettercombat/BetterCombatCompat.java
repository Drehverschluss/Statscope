package com.drehverschluss.statscope.compat.bettercombat;

import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.data.DataContext;
import com.drehverschluss.statscope.core.data.DataOutput;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.text.ItemKind;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Better Combat, by reflection only (no compile dependency, Better Combat is All Rights Reserved): the weapon category
 * of {@code WeaponRegistry.getAttributes(stack).category()} ("claymore") becomes the item kind of the type line through
 * Statscope's own translation keys {@code statscope.item_kind.<category>} (concept 3.4). Categories without a
 * translation give no kind, so the next source (Apotheosis category, template) is used; resource packs can add keys.
 * <p>
 * Phase 3.5 (concept 14.3): {@code attackRange()}, {@code rangeBonus()}, {@code isTwoHanded()} and {@code attacks()} for
 * the attack range by Better Combat's own rule and "Two-Handed" from the data; Better Combat's tooltip lines are then
 * replaced ({@code replaced_by}).
 */
public final class BetterCombatCompat implements CompatProvider {
    private final MethodHandle getAttributes;
    private final MethodHandle category;
    private final MethodHandle attackRange;
    private final MethodHandle rangeBonus;
    private final MethodHandle twoHanded;
    private final MethodHandle attacks;
    /** Data source of "Two-Handed": Better Combat's own line is replaced. */
    public static final String TWO_HANDED = "bettercombat:two_handed";

    public BetterCombatCompat() throws ReflectiveOperationException {
        Class<?> registry = Class.forName("net.bettercombat.logic.WeaponRegistry");
        Class<?> attributes = Class.forName("net.bettercombat.api.WeaponAttributes");
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        getAttributes = lookup.findStatic(registry, "getAttributes", MethodType.methodType(attributes, ItemStack.class));
        category = lookup.findVirtual(attributes, "category", MethodType.methodType(String.class));
        attackRange = lookup.findVirtual(attributes, "attackRange", MethodType.methodType(double.class));
        rangeBonus = lookup.findVirtual(attributes, "rangeBonus", MethodType.methodType(double.class));
        twoHanded = lookup.findVirtual(attributes, "isTwoHanded", MethodType.methodType(boolean.class));
        Class<?> attack = Class.forName("net.bettercombat.api.WeaponAttributes$Attack");
        attacks = lookup.findVirtual(attributes, "attacks", MethodType.methodType(attack.arrayType()));
    }

    @Override
    public String id() {
        return "bettercombat";
    }

    @Nullable
    @Override
    public Component itemKind(ItemStack stack) {
        return ItemKind.forCategory(weaponCategory(stack), Language.getInstance()::has);
    }

    @Nullable
    @Override
    public WeaponRange weaponRange(ItemStack stack) {
        try {
            Object attr = getAttributes.invoke(stack);
            if (attr == null) return null;
            Object[] atk = (Object[]) attacks.invoke(attr);
            return new WeaponRange((double) attackRange.invoke(attr), (double) rangeBonus.invoke(attr), (boolean) twoHanded.invoke(attr),
                atk != null && atk.length > 0);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /** "Two-Handed" from the weapon data, joined into the type line like Better Combat's own line. */
    @Override
    public void contribute(ItemStack stack, DataContext ctx, DataOutput out) {
        WeaponRange w = weaponRange(stack);
        if (w == null || !w.twoHanded()) return;
        out.add(TooltipLine.data(Component.translatable("statscope.two_handed").withStyle(ChatFormatting.GRAY), SectionId.TYPE, "bettercombat",
            "data:two_handed", Visibility.ALWAYS).withJoin(true));
        out.activate(TWO_HANDED);
    }

    /**
     * The Better Combat weapon category of the item ("claymore"), or null. Not named {@code category}: that method of
     * {@link CompatProvider} means the equipment category (Apotheosis) and must stay null here.
     */
    @Nullable
    public String weaponCategory(ItemStack stack) {
        try {
            Object attr = getAttributes.invoke(stack);
            return attr == null ? null : (String) category.invoke(attr);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }
}
