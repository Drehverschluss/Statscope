package com.drehverschluss.statscope.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

/**
 * Statscope's own keys (concept 5): "Abilities" (left Alt) and "Info" (left Ctrl), "Compare" (left Shift), the
 * comparison mode switch, the style switch and the debug key (all three unbound), rebindable in the controls.
 * {@link KeyMapping#isDown()} stays false inside container screens, so the bound key is read from GLFW directly.
 */
public final class StatscopeKeys {
    public static final String CATEGORY = "key.categories.statscope";
    public static final KeyMapping ABILITIES = new KeyMapping("key.statscope.abilities", KeyConflictContext.GUI,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, CATEGORY);
    public static final KeyMapping INFO = new KeyMapping("key.statscope.info", KeyConflictContext.GUI,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_CONTROL, CATEGORY);
    /** Comparison with the equipped item (phase 4, concept 6), held while hovering. */
    public static final KeyMapping COMPARE = new KeyMapping("key.statscope.compare", KeyConflictContext.GUI,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_SHIFT, CATEGORY);
    /** Switches the comparison mode (off, compact, inline, side by side); not bound by default. */
    public static final KeyMapping CYCLE_COMPARE = new KeyMapping("key.statscope.compare_mode", KeyConflictContext.UNIVERSAL,
        InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY);
    /** Switches the style (phase 5); not bound by default. */
    public static final KeyMapping CYCLE_STYLE = new KeyMapping("key.statscope.style", KeyConflictContext.UNIVERSAL,
        InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY);
    /** Held while hovering: section, rule, ident and source of every line (phase 5); not bound by default. */
    public static final KeyMapping DEBUG = new KeyMapping("key.statscope.debug", KeyConflictContext.GUI,
        InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY);

    private StatscopeKeys() {}

    static void register(RegisterKeyMappingsEvent e) {
        e.register(ABILITIES);
        e.register(INFO);
        e.register(COMPARE);
        e.register(CYCLE_COMPARE);
        e.register(CYCLE_STYLE);
        e.register(DEBUG);
    }

    /** True while the bound key (and its modifier, if any) is held. Render thread only. */
    public static boolean isDown(KeyMapping mapping) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) return false;
        InputConstants.Key key = mapping.getKey();
        if (key.equals(InputConstants.UNKNOWN)) return false;
        long window = mc.getWindow().getWindow();
        boolean down = switch (key.getType()) {
            case KEYSYM -> InputConstants.isKeyDown(window, key.getValue());
            case MOUSE -> GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
            case SCANCODE -> false;
        };
        if (!down) return false;
        // KeyModifier.NONE means "no modifier required" here (NeoForge treats it as inactive in GUIs while Shift/Ctrl/Alt is held)
        KeyModifier mod = mapping.getKeyModifier();
        return mod == KeyModifier.NONE || mod.isActive(KeyConflictContext.GUI);
    }

    public static Component name(KeyMapping mapping) {
        return mapping.getTranslatedKeyMessage();
    }

    /**
     * Short key name for the key hint ("Alt", "Ctrl"/"Strg"): own translation {@code statscope.key.<key name>} for the
     * usual modifier keys, otherwise the game's name of the bound key (rebound keys show their real name).
     */
    public static Component shortName(KeyMapping mapping) {
        if (mapping.getKeyModifier() != KeyModifier.NONE) return mapping.getTranslatedKeyMessage();
        String key = "statscope." + mapping.getKey().getName();
        return net.minecraft.locale.Language.getInstance().has(key) ? Component.translatable(key) : mapping.getTranslatedKeyMessage();
    }
}
