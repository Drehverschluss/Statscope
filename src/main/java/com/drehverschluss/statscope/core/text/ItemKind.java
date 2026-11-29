package com.drehverschluss.statscope.core.text;

import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Item kind of the type line (concept 3.4): armor by its slot; otherwise the Better Combat category → Statscope's
 * translation key, then the answers of the other integrations (Apotheosis category), then the template or slot.
 */
public final class ItemKind {
    public static final String PREFIX = "statscope.item_kind.";

    private ItemKind() {}

    /** "claymore" → {@code statscope.item_kind.claymore}, only if that key is translated; else null. */
    @Nullable
    public static Component forCategory(@Nullable String category, Predicate<String> hasKey) {
        if (category == null || category.isBlank()) return null;
        String key = PREFIX + category.trim().toLowerCase(Locale.ROOT);
        return hasKey.test(key) ? Component.translatable(key) : null;
    }

    /**
     * Armor by slot ({@code statscope.item_kind.armor.<slot>}); otherwise the first non-null answer of the sources, else
     * jewelry by its slot name, otherwise {@code statscope.item_kind.template.<template>}.
     *
     * @param armorSlot equipment slot name of armor ("chest"), or null
     * @param slotName  readable slot name of the item ("Ring"), or null
     */
    @Nullable
    public static Component resolve(List<Supplier<Component>> sources, String template, @Nullable String armorSlot,
                                    @Nullable Component slotName, Predicate<String> hasKey) {
        // armor is named by its slot ("Chest Armor"), before the integrations (feedback at HALT 1)
        if ((template.equals("armor") || template.equals("caster_armor")) && armorSlot != null) {
            String key = PREFIX + "armor." + armorSlot;
            if (hasKey.test(key)) return Component.translatable(key);
        }
        for (Supplier<Component> s : sources) {
            Component c = s.get();
            if (c != null) return c;
        }
        if (template.equals("jewelry") && slotName != null) return slotName;
        String key = PREFIX + "template." + template;
        return hasKey.test(key) ? Component.translatable(key) : null;
    }
}
