package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.core.compare.CompareRules;
import com.drehverschluss.statscope.core.data.CompatProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the equipped item(s) to compare with (phase 4, concept 6 "Plan Phase 4"), by the {@code compare.partners}
 * rules of the template:
 * <ul>
 * <li>weapons, tools and shields: main or off hand (rule order), first match; same Apotheosis category (without
 *     Apotheosis: same template), tools also by digging action (pickaxe against pickaxe, not against an axe)</li>
 * <li>armor: the same slot</li>
 * <li>jewelry: every curio slot of the same type. The main partner is the ring that equipping replaces: with a free
 *     slot nothing is replaced (Accessories and Curios put it into the first free slot), with all slots full the first
 *     one (Accessories' {@code canEquipAccessory} swaps the first filled slot).</li>
 * </ul>
 * If the hovered stack is itself one of the equipped stacks, there is no comparison at all.
 */
public final class ComparePartners {
    /** Digging actions that tell tool kinds apart. */
    private static final List<ItemAbility> DIG = List.of(ItemAbilities.PICKAXE_DIG, ItemAbilities.AXE_DIG, ItemAbilities.SHOVEL_DIG,
        ItemAbilities.HOE_DIG, ItemAbilities.SHEARS_DIG, ItemAbilities.SWORD_DIG);

    /**
     * An equipped item.
     *
     * @param slot slot id ("mainhand", "chest", "ring/0")
     */
    public record Partner(ItemStack stack, String slot) {}

    /**
     * Result of the search.
     *
     * @param self     the hovered stack is equipped itself: no comparison
     * @param partners matching equipped items, the main partner first
     * @param replaces equipping the hovered item replaces the main partner (false: a free slot is left)
     * @param freeSlot name of the free slot type ("Ring"), or null
     */
    public record Result(boolean self, List<Partner> partners, boolean replaces, @Nullable Component freeSlot) {
        static final Result SELF = new Result(true, List.of(), false, null);
        static final Result NONE = new Result(false, List.of(), false, null);

        @Nullable
        public Partner main() {
            return partners.isEmpty() ? null : partners.get(0);
        }

        /** Hash of what the comparison depends on (for the cache key). */
        public int hash() {
            int h = Objects.hash(self, replaces);
            for (Partner p : partners) h = 31 * h + ItemStack.hashItemAndComponents(p.stack) * 7 + p.stack.getCount() + p.slot.hashCode();
            return h;
        }
    }

    private ComparePartners() {}

    public static Result find(ItemStack hovered, EquipmentDetector.Equipment eq, Player player) {
        if (isEquipped(hovered, player)) return Result.SELF;
        CompareRules.PartnerRule rule = RulesLoader.rules().compare().partner(eq.template());
        if (rule == null) return Result.NONE;
        List<Partner> partners = new ArrayList<>();
        boolean replaces = true;
        Component freeSlot = null;
        for (String token : rule.slots()) {
            String t = token.toLowerCase(Locale.ROOT);
            if (t.equals(CompareRules.CURIOS)) {
                List<Partner> filled = new ArrayList<>();
                Component[] free = {null};
                for (CompatProvider p : CompatManager.active()) {
                    p.equippedSlots(hovered, player, (id, index, name, stack) -> {
                        if (stack.isEmpty()) {
                            if (free[0] == null) free[0] = name;
                        } else if (matches(hovered, eq, stack, rule.match())) {
                            filled.add(new Partner(stack, id + "/" + index));
                        }
                    });
                }
                if (filled.isEmpty()) continue;
                partners.addAll(filled);
                replaces = free[0] == null;
                freeSlot = free[0];
                break;
            }
            ItemStack stack = slotStack(t, hovered, player);
            if (stack != null && !stack.isEmpty() && matches(hovered, eq, stack, rule.match())) {
                partners.add(new Partner(stack, t.equals(CompareRules.SAME_SLOT) ? player.getEquipmentSlotForItem(hovered).getName() : t));
                break;
            }
        }
        return partners.isEmpty() ? Result.NONE : new Result(false, List.copyOf(partners), replaces, freeSlot);
    }

    /** The stack in a vanilla slot token, or null for unknown tokens. */
    @Nullable
    private static ItemStack slotStack(String token, ItemStack hovered, Player player) {
        return switch (token) {
            // read the inventory itself: Better Combat answers getItemBySlot(OFFHAND) with an empty stack while a two-handed weapon is held
            case CompareRules.MAINHAND -> player.getInventory().getSelected();
            case CompareRules.OFFHAND -> player.getInventory().offhand.get(0);
            case CompareRules.SAME_SLOT -> {
                EquipmentSlot slot = player.getEquipmentSlotForItem(hovered);
                yield slot.isArmor() ? player.getInventory().getArmor(slot.getIndex()) : null;
            }
            default -> {
                for (EquipmentSlot s : EquipmentSlot.values()) {
                    if (s.isArmor() && s.getName().equals(token)) yield player.getInventory().getArmor(s.getIndex());
                }
                yield null;
            }
        };
    }

    private static boolean matches(ItemStack hovered, EquipmentDetector.Equipment eq, ItemStack other, CompareRules.Match match) {
        EquipmentDetector.Equipment oe = EquipmentDetector.detect(other);
        if (oe == null) return false;
        return switch (match) {
            case SLOT -> true;
            case TEMPLATE -> oe.template().equals(eq.template());
            case CATEGORY -> sameCategory(hovered, eq, other, oe);
            case TOOL_KIND -> sameCategory(hovered, eq, other, oe) && sameToolKind(hovered, other);
        };
    }

    /** Same Apotheosis category; without one (no Apotheosis, or not categorized) the same template. */
    private static boolean sameCategory(ItemStack a, EquipmentDetector.Equipment ea, ItemStack b, EquipmentDetector.Equipment eb) {
        for (CompatProvider p : CompatManager.active()) {
            String ca = p.category(a), cb = p.category(b);
            if (ca != null || cb != null) return Objects.equals(ca, cb);
        }
        return ea.template().equals(eb.template());
    }

    /** At least one shared digging action; items without any count as the same kind. */
    private static boolean sameToolKind(ItemStack a, ItemStack b) {
        boolean anyA = false, anyB = false;
        for (ItemAbility ab : DIG) {
            boolean x = a.canPerformAction(ab), y = b.canPerformAction(ab);
            if (x && y) return true;
            anyA |= x;
            anyB |= y;
        }
        return !anyA && !anyB;
    }

    /** The hovered stack is one of the player's equipped stacks (same object). */
    private static boolean isEquipped(ItemStack hovered, Player player) {
        var inv = player.getInventory();
        if (inv.getSelected() == hovered || inv.offhand.get(0) == hovered) return true;
        for (ItemStack a : inv.armor) if (a == hovered) return true;
        boolean[] found = {false};
        for (CompatProvider p : CompatManager.active()) {
            p.equippedSlots(hovered, player, (id, index, name, stack) -> {
                if (stack == hovered) found[0] = true;
            });
        }
        return found[0];
    }
}
