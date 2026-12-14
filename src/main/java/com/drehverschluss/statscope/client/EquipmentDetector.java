package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.Statscope;
import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.rules.RuleSet;
import com.drehverschluss.statscope.core.rules.TagTemplate;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.TridentItem;
import org.jetbrains.annotations.Nullable;

/**
 * Decides whether an item is equipment and which template it gets (concept 8). Order: own tags
 * {@code statscope:exclude} and {@code statscope:template/<template>}, Apotheosis' loot category, the tags of the rule
 * file, then the item class; {@code statscope:include} makes anything else a lean "tool". Items that give a spell
 * school get the caster template. Results are cached per item and component hash; a hit also checks the components
 * themselves (a copy of the stack is kept), because two different stacks can share the hash (concept 16.4).
 */
public final class EquipmentDetector {
    public static final TagKey<Item> INCLUDE = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Statscope.MODID, "include"));
    public static final TagKey<Item> EXCLUDE = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Statscope.MODID, "exclude"));

    /**
     * @param template template id (melee, ranged, caster_weapon, armor, caster_armor, shield, jewelry, tool)
     * @param via      how it was found (for the dump)
     */
    public record Equipment(String template, String via) {}

    private record Key(Item item, int hash) {}

    /** A result and the stack (copy) it was found for. */
    private record Entry(ItemStack stack, Equipment equipment) {}

    private static final Equipment NONE = new Equipment("", "none");
    private static final Map<Key, Entry> CACHE = new LinkedHashMap<>(128, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Entry> eldest) {
            return size() > 256;
        }
    };

    private EquipmentDetector() {}

    static synchronized void invalidate() {
        CACHE.clear();
    }

    /** Equipment info, or null for every other item (its tooltip stays untouched). */
    @Nullable
    public static synchronized Equipment detect(ItemStack stack) {
        if (stack.isEmpty()) return null;
        Key k = new Key(stack.getItem(), ItemStack.hashItemAndComponents(stack));
        Entry en = CACHE.get(k);
        if (en == null || !ItemStack.isSameItemSameComponents(en.stack(), stack)) {
            en = new Entry(stack.copyWithCount(1), compute(stack, RulesLoader.rules()));
            CACHE.put(k, en);
        }
        Equipment e = en.equipment();
        return e == NONE ? null : e;
    }

    private static Equipment compute(ItemStack stack, RuleSet rules) {
        if (stack.is(EXCLUDE)) return NONE;
        String template = null, via = null;
        for (TagTemplate t : rules.tags()) {
            if (t.tag().getNamespace().equals(Statscope.MODID) && stack.is(TagKey.create(Registries.ITEM, t.tag()))) {
                template = t.template();
                via = "tag #" + t.tag();
                break;
            }
        }
        if (template == null) {
            for (CompatProvider p : CompatManager.active()) {
                String cat = p.category(stack);
                if (cat == null) continue;
                String t = rules.templateForApotheosisCategory(cat);
                if (t != null) {
                    template = t;
                    via = p.id() + " category " + cat;
                }
                break;
            }
        }
        if (template == null) {
            for (TagTemplate t : rules.tags()) {
                if (!t.tag().getNamespace().equals(Statscope.MODID) && stack.is(TagKey.create(Registries.ITEM, t.tag()))) {
                    template = t.template();
                    via = "tag #" + t.tag();
                    break;
                }
            }
        }
        if (template == null) {
            template = byClass(stack.getItem());
            if (template != null) via = "class " + stack.getItem().getClass().getSimpleName();
        }
        if (template == null && stack.is(INCLUDE)) {
            template = "tool";
            via = "tag #" + INCLUDE.location();
        }
        if (template == null) return NONE;
        if (!Schools.of(rules).isEmpty() && givesSchool(stack, rules)) {
            String caster = rules.casterTemplate(template);
            if (!caster.equals(template)) {
                via = via + ", spell school → " + caster;
                template = caster;
            }
        }
        return new Equipment(template, via);
    }

    @Nullable
    private static String byClass(Item item) {
        if (item instanceof ShieldItem) return "shield";
        if (item instanceof BowItem || item instanceof CrossbowItem) return "ranged";
        if (item instanceof SwordItem || item instanceof TridentItem) return "melee";
        if (item instanceof ArmorItem || item instanceof ElytraItem) return "armor";
        if (item instanceof DiggerItem || item instanceof ShearsItem || item instanceof TieredItem) return "tool";
        return null;
    }

    /**
     * The item itself gives a spell school: affixes and socketed gems do not count (phase 6, HALT 1: a claymore with a
     * frost gem stays a melee weapon). Modifiers other mods add by event still count (staffs of addons).
     */
    private static boolean givesSchool(ItemStack stack, RuleSet rules) {
        java.util.List<String> extra = new java.util.ArrayList<>();
        for (CompatProvider p : CompatManager.active()) {
            p.describeModifiers(stack, RulesLoader.style(), (kind, prefix, label, star, info) -> {
                if (kind == com.drehverschluss.statscope.core.model.AttributePart.Kind.AFFIX
                    || kind == com.drehverschluss.statscope.core.model.AttributePart.Kind.GEM) extra.add(prefix);
            });
        }
        boolean[] found = {false};
        for (EquipmentSlotGroup g : EquipmentSlotGroup.values()) {
            stack.forEachModifier(g, (Holder<Attribute> attr, net.minecraft.world.entity.ai.attributes.AttributeModifier mod) -> {
                String id = mod.id().toString();
                for (String pre : extra) if (id.startsWith(pre)) return;
                if (!found[0] && mod.amount() > 0 && attr.unwrapKey().map(key -> Schools.of(rules).contains(key.location())).orElse(false)) {
                    found[0] = true;
                }
            });
            if (found[0]) return true;
        }
        return false;
    }
}
