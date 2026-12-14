package com.drehverschluss.statscope.core.cache;

import com.mojang.datafixers.util.Either;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * What a cached tooltip was built from (concept 16.4): the item (item, count and components), the incoming tooltip elements
 * (text with its formatting, tooltip components) and the equipped items it was compared with. A cache entry only counts as a
 * hit when all of it is still the same; the int hash in {@link TooltipCache.Key} only finds the entry. Two different stacks
 * can share that hash: NeoForge adds up {@code 31^k * value.hashCode()} per component, so a component whose value hashes to 0
 * (Flaskborne's {@code charges = 0}) gives the same number as no component at all.
 * <p>
 * Everything is copied once when the entry is stored (stack copy, text frozen as new components). The check, which runs every
 * frame, only compares and copies nothing.
 */
public final class TooltipSource {
    /** Below this depth tooltip components are compared field by field; deeper, their type is enough. */
    private static final int MAX_DEPTH = 4;

    private final ItemStack stack;
    @Nullable
    private final List<Either<FormattedText, TooltipComponent>> inputs;
    private final List<ItemStack> partners;

    private TooltipSource(ItemStack stack, @Nullable List<Either<FormattedText, TooltipComponent>> inputs, List<ItemStack> partners) {
        this.stack = stack;
        this.inputs = inputs;
        this.partners = partners;
    }

    /**
     * @param inputs   the tooltip elements as they came in, or null when only the item counts (models of equipped items: their
     *                 lines are not known before they are built, those entries live 750 ms)
     * @param partners the equipped items of the comparison, empty without one
     */
    public static TooltipSource of(ItemStack stack, @Nullable List<Either<FormattedText, TooltipComponent>> inputs, List<ItemStack> partners) {
        List<Either<FormattedText, TooltipComponent>> in = null;
        if (inputs != null) {
            in = new ArrayList<>(inputs.size());
            for (Either<FormattedText, TooltipComponent> e : inputs) {
                FormattedText t = e.left().orElse(null);
                in.add(t instanceof Component c ? Either.left(freeze(c)) : e);
            }
            in = List.copyOf(in);
        }
        List<ItemStack> ps = new ArrayList<>(partners.size());
        for (ItemStack p : partners) ps.add(p.copy());
        return new TooltipSource(stack.copy(), in, List.copyOf(ps));
    }

    /** Same item (item, count, components), same incoming elements (unless they were not stored) and the same equipped items. */
    public boolean matches(ItemStack stack, @Nullable List<Either<FormattedText, TooltipComponent>> inputs, List<ItemStack> partners) {
        if (!ItemStack.matches(this.stack, stack)) return false;
        if (this.inputs != null && (inputs == null || !sameElements(this.inputs, inputs))) return false;
        if (this.partners.size() != partners.size()) return false;
        for (int i = 0; i < partners.size(); i++) {
            if (!ItemStack.matches(this.partners.get(i), partners.get(i))) return false;
        }
        return true;
    }

    /** Only the item: for the list of tooltips that fell back to the text view and for checks without the lines. */
    public boolean sameItem(ItemStack stack) {
        return ItemStack.matches(this.stack, stack);
    }

    // ------------------------------------------------------------------------------------------------ comparison

    /** Same number of elements, same order, each the same (text with formatting, tooltip components by type and value). */
    public static boolean sameElements(List<Either<FormattedText, TooltipComponent>> a, List<Either<FormattedText, TooltipComponent>> b) {
        if (a == b) return true;
        int n = a.size();
        if (n != b.size()) return false;
        for (int i = 0; i < n; i++) {
            if (!sameElement(a.get(i), b.get(i))) return false;
        }
        return true;
    }

    static boolean sameElement(Either<FormattedText, TooltipComponent> a, Either<FormattedText, TooltipComponent> b) {
        if (a == b) return true;
        FormattedText ta = a.left().orElse(null), tb = b.left().orElse(null);
        if ((ta == null) != (tb == null)) return false;
        if (ta != null) return sameText(ta, tb);
        return sameValue(a.right().orElse(null), b.right().orElse(null), 0);
    }

    static boolean sameText(FormattedText a, FormattedText b) {
        if (a == b) return true;
        if (a instanceof Component ca && b instanceof Component cb) return sameComponent(ca, cb);
        if (a instanceof Component || b instanceof Component) return false;
        // plain FormattedText (rare in tooltips): it has no equals, the text is all there is to compare
        return a.getClass() == b.getClass() && a.getString().equals(b.getString());
    }

    /** Contents, style (color, bold, …, events, font) and siblings, whatever class implements the component. */
    public static boolean sameComponent(Component a, Component b) {
        if (a == b) return true;
        if (!a.getContents().equals(b.getContents()) || !a.getStyle().equals(b.getStyle())) return false;
        List<Component> sa = a.getSiblings(), sb = b.getSiblings();
        int n = sa.size();
        if (n != sb.size()) return false;
        for (int i = 0; i < n; i++) {
            if (!sameComponent(sa.get(i), sb.get(i))) return false;
        }
        return true;
    }

    /**
     * Tooltip components and their parts: stacks by item, count and components, text as above, lists and optionals element by
     * element, records field by field, other classes by their equals; a class without equals by its type only.
     */
    static boolean sameValue(@Nullable Object a, @Nullable Object b, int depth) {
        if (a == b) return true;
        if (a == null || b == null || a.getClass() != b.getClass()) return false;
        if (a instanceof ItemStack sa) return ItemStack.matches(sa, (ItemStack) b);
        if (a instanceof Component ca) return sameComponent(ca, (Component) b);
        if (a instanceof FormattedText fa) return sameText(fa, (FormattedText) b);
        if (a instanceof Number || a instanceof String || a instanceof Boolean || a instanceof Enum<?>) return a.equals(b);
        if (depth >= MAX_DEPTH) return true;
        if (a instanceof List<?> la) {
            List<?> lb = (List<?>) b;
            if (la.size() != lb.size()) return false;
            for (int i = 0; i < la.size(); i++) {
                if (!sameValue(la.get(i), lb.get(i), depth + 1)) return false;
            }
            return true;
        }
        if (a instanceof Optional<?> oa) {
            Optional<?> ob = (Optional<?>) b;
            return oa.isPresent() == ob.isPresent() && (oa.isEmpty() || sameValue(oa.get(), ob.get(), depth + 1));
        }
        Method[] acc = a.getClass().isRecord() ? ACCESSORS.get(a.getClass()) : null;
        if (acc != null) {
            try {
                for (Method m : acc) {
                    if (!sameValue(m.invoke(a), m.invoke(b), depth + 1)) return false;
                }
                return true;
            } catch (ReflectiveOperationException | RuntimeException e) {
                return a.equals(b);
            }
        }
        return !OWN_EQUALS.get(a.getClass()) || a.equals(b);
    }

    /** Accessors of a record, or null when they cannot be called (then the record's equals decides). */
    private static final ClassValue<Method[]> ACCESSORS = new ClassValue<>() {
        @Override
        @Nullable
        protected Method[] computeValue(Class<?> type) {
            try {
                RecordComponent[] rc = type.getRecordComponents();
                Method[] m = new Method[rc.length];
                for (int i = 0; i < rc.length; i++) {
                    m[i] = rc[i].getAccessor();
                    m[i].setAccessible(true);
                }
                return m;
            } catch (RuntimeException e) {
                return null;
            }
        }
    };

    /** Whether a class (or a parent below Object) declares equals. */
    private static final ClassValue<Boolean> OWN_EQUALS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("equals", Object.class).getDeclaringClass() != Object.class;
            } catch (NoSuchMethodException e) {
                return false;
            }
        }
    };

    // ------------------------------------------------------------------------------------------------ copies

    /**
     * A copy of a text that later changes to the original (another mod or a view appending to the same object) cannot reach:
     * new components for the node, its siblings and the text arguments of a translation. Contents and styles are immutable.
     */
    static Component freeze(Component c) {
        ComponentContents contents = c.getContents();
        if (contents instanceof TranslatableContents tc && hasComponentArg(tc)) {
            Object[] args = tc.getArgs().clone();
            for (int i = 0; i < args.length; i++) {
                if (args[i] instanceof Component ac) args[i] = freeze(ac);
            }
            contents = new TranslatableContents(tc.getKey(), tc.getFallback(), args);
        }
        MutableComponent m = MutableComponent.create(contents).setStyle(c.getStyle());
        for (Component s : c.getSiblings()) m.append(freeze(s));
        return m;
    }

    private static boolean hasComponentArg(TranslatableContents tc) {
        for (Object o : tc.getArgs()) if (o instanceof Component) return true;
        return false;
    }
}
