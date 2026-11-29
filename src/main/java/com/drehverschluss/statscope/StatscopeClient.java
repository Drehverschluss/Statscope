package com.drehverschluss.statscope;

import com.drehverschluss.statscope.client.StatscopeClientSetup;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

// Client entry point. Never loaded on a dedicated server, so client classes are safe here.
@Mod(value = Statscope.MODID, dist = Dist.CLIENT)
public class StatscopeClient {
    public StatscopeClient(IEventBus modBus, ModContainer container) {
        StatscopeClientSetup.init(modBus, container);
    }
}
