package com.drehverschluss.statscope;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;

// Client entry point. Never loaded on a dedicated server, so client classes are safe here.
@Mod(value = Statscope.MODID, dist = Dist.CLIENT)
public class StatscopeClient {
    public StatscopeClient() {
    }
}
