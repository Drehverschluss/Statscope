package com.drehverschluss.statscope;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

// Common entry point. Also loaded on a dedicated server, so it must never touch client classes.
@Mod(Statscope.MODID)
public class Statscope {
    public static final String MODID = "statscope";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Statscope(IEventBus modEventBus, ModContainer modContainer) {
    }
}
