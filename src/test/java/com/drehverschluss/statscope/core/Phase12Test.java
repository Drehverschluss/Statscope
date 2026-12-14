package com.drehverschluss.statscope.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.drehverschluss.statscope.core.cache.TooltipCache;
import com.drehverschluss.statscope.core.cache.TooltipSource;
import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

/**
 * Phase 12 (0.1.5, concept 16.4): a cache hit only counts when the item and the incoming tooltip elements are really the same.
 * The flask case is rebuilt with a vanilla component: {@code minecraft:damage = 0} on a stick hashes like no component at
 * all, as Flaskborne's {@code charges = 0} does ("missing = full").
 */
class Phase12Test {
    private record Entry(String text, TooltipSource source) {}

    /** A tooltip-like source for the tests: name, "Restores … (life)" and "Charges: c / 30". */
    private static List<Either<FormattedText, TooltipComponent>> lines(String name, int life, int charges, ChatFormatting color) {
        List<Either<FormattedText, TooltipComponent>> l = new ArrayList<>();
        l.add(Either.left(Component.literal(name)));
        l.add(Either.left(Component.translatable("restores", Component.literal("25%"), Component.literal("(" + life + ")")).withStyle(ChatFormatting.BLUE)));
        l.add(Either.left(Component.literal("Charges: " + charges + " / 30").withStyle(color)));
        return l;
    }

    private static List<Either<FormattedText, TooltipComponent>> lines(int life, int charges) {
        return lines("Flask", life, charges, ChatFormatting.GRAY);
    }

    private static TooltipCache.Key key(int hash) {
        return new TooltipCache.Key(hash, 1, 0, false, "en_us", "hybrid@2.0", 3, true, 0, 0);
    }

    /** Like TooltipHandler: look up with the check, build and store on a miss. */
    private static String show(TooltipCache<Entry> cache, ItemStack stack, List<Either<FormattedText, TooltipComponent>> in, List<ItemStack> partners) {
        TooltipCache.Key k = key(ItemStack.hashItemAndComponents(stack));
        Entry e = cache.get(k, x -> x.source().matches(stack, in, partners));
        if (e != null) return e.text();
        String built = in.get(2).left().orElseThrow().getString();
        cache.put(k, new Entry(built, TooltipSource.of(stack, in, partners)), -1);
        return built;
    }

    // ------------------------------------------------------------------------------------------------ the cause

    @Test
    void zeroValuedComponentHashesLikeNoComponent() {
        ItemStack plain = new ItemStack(Items.STICK);
        ItemStack zero = plain.copy();
        zero.set(DataComponents.DAMAGE, 0);
        ItemStack ten = plain.copy();
        ten.set(DataComponents.DAMAGE, 10);
        // NeoForge sums 31^k * value.hashCode() per component: a value with hash 0 adds nothing
        assertEquals(ItemStack.hashItemAndComponents(plain), ItemStack.hashItemAndComponents(zero));
        assertFalse(ItemStack.isSameItemSameComponents(plain, zero));
        assertTrue(ItemStack.hashItemAndComponents(plain) != ItemStack.hashItemAndComponents(ten));
    }

    /** The flask from the pack: full (no component) → 20 → 10 → 0; at 0 the hash is the one of "full" again. */
    @Test
    void flaskDrunkEmptyShowsZero() {
        TooltipCache<Entry> c = new TooltipCache<>(64, () -> 0);
        ItemStack flask = new ItemStack(Items.STICK); // the same object all the time: a sip only changes the component
        assertEquals("Charges: 30 / 30", show(c, flask, lines(5, 30), List.of()));
        for (int n : new int[] {20, 10, 0}) {
            flask.set(DataComponents.DAMAGE, n);
            assertEquals("Charges: " + n + " / 30", show(c, flask, lines(5, n), List.of()), "after the sip to " + n);
        }
        assertEquals(1, c.stale(), "only the empty flask met the entry of the full one");
        // and again: the entry was replaced, now it is a hit
        long hits = c.hits();
        assertEquals("Charges: 0 / 30", show(c, flask, lines(5, 0), List.of()));
        assertEquals(hits + 1, c.hits());
    }

    // ------------------------------------------------------------------------------------------------ item

    @Test
    void sameHashOtherItemOrComponentsIsNoHit() {
        TooltipCache<Entry> c = new TooltipCache<>(64, () -> 0);
        ItemStack stick = new ItemStack(Items.STICK);
        List<Either<FormattedText, TooltipComponent>> in = lines(5, 30);
        c.put(key(42), new Entry("stick", TooltipSource.of(stick, in, List.of())), -1);
        ItemStack diamond = new ItemStack(Items.DIAMOND);
        assertNull(c.get(key(42), x -> x.source().matches(diamond, in, List.of())), "other item under the same number");
        c.put(key(42), new Entry("stick", TooltipSource.of(stick, in, List.of())), -1);
        ItemStack named = stick.copy();
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Stick"));
        assertNull(c.get(key(42), x -> x.source().matches(named, in, List.of())), "other components under the same number");
        c.put(key(42), new Entry("stick", TooltipSource.of(stick, in, List.of())), -1);
        assertNull(c.get(key(42), x -> x.source().matches(stick.copyWithCount(2), in, List.of())), "other count");
        c.put(key(42), new Entry("stick", TooltipSource.of(stick, in, List.of())), -1);
        assertEquals("stick", c.get(key(42), x -> x.source().matches(new ItemStack(Items.STICK), lines(5, 30), List.of())).text(), "all the same: hit");
        assertEquals(3, c.stale());
    }

    /** The stored copy does not follow later changes of the stack it was taken from. */
    @Test
    void storedStackIsACopy() {
        ItemStack s = new ItemStack(Items.STICK);
        TooltipSource src = TooltipSource.of(s, lines(5, 30), List.of());
        s.set(DataComponents.DAMAGE, 3);
        assertFalse(src.matches(s, lines(5, 30), List.of()));
        assertFalse(src.sameItem(s));
        s.remove(DataComponents.DAMAGE);
        assertTrue(src.matches(s, lines(5, 30), List.of()));
    }

    // ------------------------------------------------------------------------------------------------ incoming lines

    @Test
    void otherLineIsNoHit() {
        ItemStack s = new ItemStack(Items.STICK);
        TooltipSource src = TooltipSource.of(s, lines(5, 30), List.of());
        assertTrue(src.matches(s, lines(5, 30), List.of()), "everything the same, built anew");
        assertFalse(src.matches(s, lines(5, 0), List.of()), "30 / 30 → 0 / 30");
        assertFalse(src.matches(s, lines(10, 30), List.of()), "(5) → (10) inside a translation argument");
        assertFalse(src.matches(s, lines("Flask", 5, 30, ChatFormatting.RED), List.of()), "only another color");
        List<Either<FormattedText, TooltipComponent>> bold = lines(5, 30);
        bold.set(0, Either.left(Component.literal("Flask").withStyle(ChatFormatting.BOLD)));
        assertFalse(src.matches(s, bold, List.of()), "only bold");
        List<Either<FormattedText, TooltipComponent>> more = lines(5, 30);
        more.add(Either.left(Component.literal("Cooldown: 3 s")));
        assertFalse(src.matches(s, more, List.of()), "one more line");
        List<Either<FormattedText, TooltipComponent>> swapped = lines(5, 30);
        swapped.add(1, swapped.remove(2));
        assertFalse(src.matches(s, swapped, List.of()), "other order");
        List<Either<FormattedText, TooltipComponent>> sibling = lines(5, 30);
        sibling.set(2, Either.left(Component.literal("Charges: 30 / 30").withStyle(ChatFormatting.GRAY).append(" (10 per use)")));
        assertFalse(src.matches(s, sibling, List.of()), "a sibling more");
    }

    /** A view or another mod that appends to the same line object later cannot change what was stored. */
    @Test
    void storedTextIsFrozen() {
        ItemStack s = new ItemStack(Items.STICK);
        List<Either<FormattedText, TooltipComponent>> in = lines(5, 30);
        TooltipSource src = TooltipSource.of(s, in, List.of());
        MutableComponent line = (MutableComponent) in.get(2).left().orElseThrow();
        line.append(" changed later").withStyle(ChatFormatting.GOLD);
        assertTrue(src.matches(s, lines(5, 30), List.of()), "the fresh lines of the next frame still match");
        assertFalse(src.matches(s, in, List.of()), "the changed line does not");
    }

    // ------------------------------------------------------------------------------------------------ tooltip components

    private record Image(ItemStack stack, List<Integer> gems) implements TooltipComponent {}

    private static final class NoEquals implements TooltipComponent {
        final int n;

        NoEquals(int n) {
            this.n = n;
        }
    }

    private static final class OtherNoEquals implements TooltipComponent {}

    @Test
    void tooltipComponentsByTypeAndValue() {
        ItemStack s = new ItemStack(Items.STICK);
        List<Either<FormattedText, TooltipComponent>> a = lines(5, 30);
        a.add(Either.right(new Image(new ItemStack(Items.EMERALD), List.of(1, 2))));
        a.add(Either.right(new NoEquals(1)));
        TooltipSource src = TooltipSource.of(s, a, List.of());

        List<Either<FormattedText, TooltipComponent>> same = lines(5, 30);
        same.add(Either.right(new Image(new ItemStack(Items.EMERALD), List.of(1, 2)))); // new objects, same values
        same.add(Either.right(new NoEquals(2))); // no equals: the type is enough
        assertTrue(src.matches(s, same, List.of()));

        List<Either<FormattedText, TooltipComponent>> otherGem = lines(5, 30);
        otherGem.add(Either.right(new Image(new ItemStack(Items.EMERALD), List.of(1, 3))));
        otherGem.add(Either.right(new NoEquals(1)));
        assertFalse(src.matches(s, otherGem, List.of()), "record field differs");

        List<Either<FormattedText, TooltipComponent>> otherStack = lines(5, 30);
        otherStack.add(Either.right(new Image(new ItemStack(Items.DIAMOND), List.of(1, 2))));
        otherStack.add(Either.right(new NoEquals(1)));
        assertFalse(src.matches(s, otherStack, List.of()), "stack inside the record differs");

        List<Either<FormattedText, TooltipComponent>> otherType = lines(5, 30);
        otherType.add(Either.right(new Image(new ItemStack(Items.EMERALD), List.of(1, 2))));
        otherType.add(Either.right(new OtherNoEquals()));
        assertFalse(src.matches(s, otherType, List.of()), "other type");

        List<Either<FormattedText, TooltipComponent>> textInstead = lines(5, 30);
        textInstead.add(Either.right(new Image(new ItemStack(Items.EMERALD), List.of(1, 2))));
        textInstead.add(Either.left(Component.literal("x")));
        assertFalse(src.matches(s, textInstead, List.of()), "text instead of a component");
    }

    // ------------------------------------------------------------------------------------------------ comparison, partners

    @Test
    void partnersAreChecked() {
        ItemStack s = new ItemStack(Items.IRON_SWORD);
        ItemStack worn = new ItemStack(Items.DIAMOND_SWORD);
        TooltipSource src = TooltipSource.of(s, lines(5, 30), List.of(worn));
        assertTrue(src.matches(s, lines(5, 30), List.of(new ItemStack(Items.DIAMOND_SWORD))));
        ItemStack damaged = worn.copy();
        damaged.set(DataComponents.DAMAGE, 0); // the sword's default: no patch, the same item
        assertTrue(src.matches(s, lines(5, 30), List.of(damaged)));
        damaged.set(DataComponents.DAMAGE, 5);
        assertFalse(src.matches(s, lines(5, 30), List.of(damaged)), "the worn item changed");
        assertFalse(src.matches(s, lines(5, 30), List.of()), "nothing worn any more");
        assertFalse(src.matches(s, lines(5, 30), List.of(worn, worn)), "one more partner");
    }

    /** Models of worn items are checked by the item only (their lines exist only once built; 750 ms). */
    @Test
    void itemOnlySource() {
        ItemStack worn = new ItemStack(Items.DIAMOND_SWORD);
        TooltipSource src = TooltipSource.of(worn, null, List.of());
        assertTrue(src.sameItem(new ItemStack(Items.DIAMOND_SWORD)));
        assertTrue(src.matches(new ItemStack(Items.DIAMOND_SWORD), null, List.of()));
        assertTrue(src.matches(new ItemStack(Items.DIAMOND_SWORD), lines(1, 1), List.of()), "lines are not stored, so not compared");
        assertFalse(src.sameItem(new ItemStack(Items.IRON_SWORD)));
    }

    // ------------------------------------------------------------------------------------------------ lifetime as before

    @Test
    void lifetimeLruInvalidateWithCheck() {
        AtomicLong now = new AtomicLong(0);
        TooltipCache<Entry> c = new TooltipCache<>(2, now::get);
        ItemStack s = new ItemStack(Items.STICK);
        List<Either<FormattedText, TooltipComponent>> in = lines(5, 30);
        c.put(key(1), new Entry("a", TooltipSource.of(s, in, List.of())), 750);
        c.put(key(2), new Entry("b", TooltipSource.of(s, in, List.of())), -1);
        assertNotNull(c.get(key(1), x -> x.source().matches(s, in, List.of())));
        now.set(800);
        assertNull(c.get(key(1), x -> x.source().matches(s, in, List.of())), "expired after 750 ms");
        assertEquals(0, c.stale(), "an expired entry is no stale hit");
        c.put(key(3), new Entry("c", TooltipSource.of(s, in, List.of())), -1);
        c.put(key(4), new Entry("d", TooltipSource.of(s, in, List.of())), -1);
        assertEquals(2, c.size());
        assertNull(c.get(key(2), x -> true), "eldest dropped (capacity 2)");
        c.invalidate();
        assertEquals(0, c.size());
    }
}
