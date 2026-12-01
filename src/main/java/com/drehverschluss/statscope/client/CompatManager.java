package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.Statscope;
import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.data.DataContext;
import com.drehverschluss.statscope.core.data.DataOutput;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/**
 * Loads the optional integrations by class name, only if their mod is present, so neither {@code core} nor
 * {@code client} refers to a compat class directly. A failing integration is switched off alone (one log line);
 * its lines then stay in the tooltip through the key rules or "Other".
 */
public final class CompatManager {
    private static final String[][] KNOWN = {
        {"bettercombat", "com.drehverschluss.statscope.compat.bettercombat.BetterCombatCompat"},
        {"apotheosis", "com.drehverschluss.statscope.compat.apotheosis.ApotheosisCompat"},
        {"spell_engine", "com.drehverschluss.statscope.compat.spellengine.SpellEngineCompat"},
        {"spell_power", "com.drehverschluss.statscope.compat.spellpower.SpellPowerCompat"},
        {"raritycore", "com.drehverschluss.statscope.compat.raritycore.RarityCoreCompat"},
        {"dungeon_difficulty", "com.drehverschluss.statscope.compat.dungeondifficulty.DungeonDifficultyCompat"},
        {"afterwear", "com.drehverschluss.statscope.compat.afterwear.AfterwearCompat"},
        {"curios", "com.drehverschluss.statscope.compat.curios.CuriosCompat"},
        {"tooltipoverhaul", "com.drehverschluss.statscope.compat.tooltipoverhaul.TooltipOverhaulCompat"},
    };
    private static final List<Guarded> PROVIDERS = new ArrayList<>();

    private CompatManager() {}

    static void init() {
        for (String[] k : KNOWN) {
            if (!ModList.get().isLoaded(k[0])) continue;
            try {
                CompatProvider p = (CompatProvider) Class.forName(k[1]).getDeclaredConstructor().newInstance();
                PROVIDERS.add(new Guarded(p));
                Statscope.LOGGER.info("Statscope: integration for {} loaded", k[0]);
            } catch (Throwable t) {
                Statscope.LOGGER.error("Statscope: integration for {} could not be loaded and stays off: {}", k[0], t.toString());
            }
        }
    }

    /** Active integrations (failed ones are left out). */
    public static List<CompatProvider> active() {
        List<CompatProvider> out = new ArrayList<>(PROVIDERS.size());
        for (Guarded g : PROVIDERS) {
            if (!g.failed) out.add(g);
        }
        return out;
    }

    /** Ids of the loaded integrations with their state, for the dump. */
    public static List<String> describe() {
        List<String> out = new ArrayList<>();
        for (Guarded g : PROVIDERS) out.add(g.id() + (g.failed ? " (failed: " + g.failure + ")" : " (active)"));
        return out;
    }

    /** Wrapper that switches an integration off on its first exception. */
    private static final class Guarded implements CompatProvider {
        private final CompatProvider inner;
        private volatile boolean failed;
        private String failure = "";

        Guarded(CompatProvider inner) {
            this.inner = inner;
        }

        private void fail(Throwable t) {
            if (failed) return;
            failed = true;
            failure = t.toString();
            Statscope.LOGGER.error("Statscope: integration {} failed and is switched off for this session: {}", inner.id(), t.toString());
            Statscope.LOGGER.debug("Statscope: stack trace of the failed integration {}", inner.id(), t);
        }

        @Override
        public String id() {
            return inner.id();
        }

        @Nullable
        @Override
        public String category(ItemStack stack) {
            if (failed) return null;
            try {
                return inner.category(stack);
            } catch (Throwable t) {
                fail(t);
                return null;
            }
        }

        @Override
        public void describeModifiers(ItemStack stack, com.drehverschluss.statscope.core.style.StyleDef style, ModifierSink sink) {
            if (failed) return;
            try {
                inner.describeModifiers(stack, style, sink);
            } catch (Throwable t) {
                fail(t);
            }
        }

        @Override
        public void exemptSkippedIds(ItemStack stack, Consumer<ResourceLocation> out) {
            if (failed) return;
            try {
                inner.exemptSkippedIds(stack, out);
            } catch (Throwable t) {
                fail(t);
            }
        }

        @Nullable
        @Override
        public Component itemKind(ItemStack stack) {
            if (failed) return null;
            try {
                return inner.itemKind(stack);
            } catch (Throwable t) {
                fail(t);
                return null;
            }
        }

        @Override
        public void spellSchools(SchoolSink sink) {
            if (failed) return;
            List<Runnable> scratch = new ArrayList<>();
            try {
                inner.spellSchools((attr, key) -> scratch.add(() -> sink.school(attr, key)));
            } catch (Throwable t) {
                fail(t);
                return;
            }
            scratch.forEach(Runnable::run);
        }

        @Override
        public void attributeGroups(ItemStack stack, Player player, GroupSink sink) {
            if (failed) return;
            List<Runnable> scratch = new ArrayList<>();
            try {
                inner.attributeGroups(stack, player, (id, name, mods, source) -> scratch.add(() -> sink.group(id, name, mods, source)));
            } catch (Throwable t) {
                fail(t);
                return;
            }
            scratch.forEach(Runnable::run);
        }

        @Override
        public void equippedSlots(ItemStack hovered, Player player, SlotSink sink) {
            if (failed) return;
            List<Runnable> scratch = new ArrayList<>();
            try {
                inner.equippedSlots(hovered, player, (id, index, name, stack) -> scratch.add(() -> sink.slot(id, index, name, stack)));
            } catch (Throwable t) {
                fail(t);
                return;
            }
            scratch.forEach(Runnable::run);
        }

        @Override
        public int sidePanelWidth(ItemStack stack) {
            if (failed) return 0;
            try {
                return inner.sidePanelWidth(stack);
            } catch (Throwable t) {
                fail(t);
                return 0;
            }
        }

        @Override
        public void nestedTooltip(boolean begin) {
            if (failed) return;
            try {
                inner.nestedTooltip(begin);
            } catch (Throwable t) {
                fail(t);
            }
        }

        @Nullable
        @Override
        public String compareConflict(String ourKey) {
            if (failed) return null;
            try {
                return inner.compareConflict(ourKey);
            } catch (Throwable t) {
                fail(t);
                return null;
            }
        }

        @Nullable
        @Override
        public WeaponRange weaponRange(ItemStack stack) {
            if (failed) return null;
            try {
                return inner.weaponRange(stack);
            } catch (Throwable t) {
                fail(t);
                return null;
            }
        }

        @Override
        public void enchantmentLevels(ItemStack stack, net.minecraft.core.HolderLookup.RegistryLookup<net.minecraft.world.item.enchantment.Enchantment> lookup,
                                      LevelSink sink) {
            if (failed) return;
            List<Runnable> scratch = new ArrayList<>();
            try {
                inner.enchantmentLevels(stack, lookup, (e, added, source) -> scratch.add(() -> sink.level(e, added, source)));
            } catch (Throwable t) {
                fail(t);
                return;
            }
            scratch.forEach(Runnable::run);
        }

        @Override
        public int headerInset(ItemStack stack) {
            if (failed) return -1;
            try {
                return inner.headerInset(stack);
            } catch (Throwable t) {
                fail(t);
                return -1;
            }
        }

        @Nullable
        @Override
        public Component rarityWord(ItemStack stack) {
            if (failed) return null;
            try {
                return inner.rarityWord(stack);
            } catch (Throwable t) {
                fail(t);
                return null;
            }
        }

        @Nullable
        @Override
        public Component headerExtra(ItemStack stack) {
            if (failed) return null;
            try {
                return inner.headerExtra(stack);
            } catch (Throwable t) {
                fail(t);
                return null;
            }
        }

        @Override
        public void contribute(ItemStack stack, DataContext ctx, DataOutput out) {
            if (failed) return;
            // collect into a scratch output first: a failure must not leave half of the data (and active sources) behind
            DataOutput scratch = new DataOutput();
            try {
                inner.contribute(stack, ctx, scratch);
            } catch (Throwable t) {
                fail(t);
                return;
            }
            scratch.lines().forEach(out::add);
            scratch.activeSources().forEach(out::activate);
            scratch.typeParts().forEach(p -> out.typePart(p.part(), p.requiresRule()));
            if (scratch.rarity() != null) out.rarity(scratch.rarity());
            if (scratch.isPlayerDependent()) out.playerDependent();
            if (scratch.powerLevel() >= 0) out.powerLevel(scratch.powerLevel());
        }
    }
}
