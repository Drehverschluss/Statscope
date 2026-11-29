package com.drehverschluss.statscope.compat.bettercombat;

import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.text.ItemKind;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Better Combat, by reflection only (no compile dependency, Better Combat is All Rights Reserved): the weapon category
 * of {@code WeaponRegistry.getAttributes(stack).category()} ("claymore") becomes the item kind of the type line through
 * Statscope's own translation keys {@code statscope.item_kind.<category>} (concept 3.4). Categories without a
 * translation give no kind, so the next source (Apotheosis category, template) is used; resource packs can add keys.
 */
public final class BetterCombatCompat implements CompatProvider {
    private final MethodHandle getAttributes;
    private final MethodHandle category;

    public BetterCombatCompat() throws ReflectiveOperationException {
        Class<?> registry = Class.forName("net.bettercombat.logic.WeaponRegistry");
        Class<?> attributes = Class.forName("net.bettercombat.api.WeaponAttributes");
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        getAttributes = lookup.findStatic(registry, "getAttributes", MethodType.methodType(attributes, ItemStack.class));
        category = lookup.findVirtual(attributes, "category", MethodType.methodType(String.class));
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
