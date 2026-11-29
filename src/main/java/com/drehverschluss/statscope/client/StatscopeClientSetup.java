package com.drehverschluss.statscope.client;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

/** Wires up the client side: config, keys, reload listener, tooltip events, commands, integrations. */
public final class StatscopeClientSetup {
    private StatscopeClientSetup() {}

    public static void init(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, StatscopeConfig.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modBus.addListener(StatscopeKeys::register);
        modBus.addListener(RulesLoader::register);
        modBus.addListener(com.drehverschluss.statscope.client.render.HybridRenderers::register);
        modBus.addListener(ModConfigEvent.Reloading.class, e -> {
            if (e.getConfig().getSpec() == StatscopeConfig.SPEC) TooltipHandler.invalidate();
        });
        CompatManager.init();
        TooltipHandler.register();
        CompareSupport.register();
        StyleSupport.register();
        SideBySide.register();
        modBus.addListener(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent.class, e -> e.enqueueWork(() -> {
            CompareSupport.checkTooltipOverhaul();
            HeaderSupport.check();
        }));
        NeoForge.EVENT_BUS.addListener(RegisterClientCommandsEvent.class, StatscopeCommands::register);
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class, e -> TooltipHandler.invalidate());
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> TooltipHandler.invalidate());
    }
}
