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
 * Statscope's own keys (concept 5): "Abilities" (left Alt) and "Info" (left Ctrl), rebindable in the controls.
 * {@link KeyMapping#isDown()} stays false inside container screens, so the bound key is read from GLFW directly.
 */
public final class StatscopeKeys {
    public static final String CATEGORY = "key.categories.statscope";
    public static final KeyMapping ABILITIES = new KeyMapping("key.statscope.abilities", KeyConflictContext.GUI,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, CATEGORY);
    public static final KeyMapping INFO = new KeyMapping("key.statscope.info", KeyConflictContext.GUI,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_CONTROL, CATEGORY);

    private StatscopeKeys() {}

    static void register(RegisterKeyMappingsEvent e) {
        e.register(ABILITIES);
        e.register(INFO);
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
