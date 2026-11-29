package com.drehverschluss.statscope.core.data;

import com.drehverschluss.statscope.core.rules.RuleSet;
import com.drehverschluss.statscope.core.style.StyleDef;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;

/**
 * Everything an integration needs to build its lines.
 *
 * @param flag     tooltip flag without Shift/Ctrl/Alt (only F3+H), the keys come separately
 * @param alt      Statscope's "abilities" key is held
 * @param ctrl     Statscope's "info" key is held
 * @param template equipment template of the item
 */
public record DataContext(Player player, Item.TooltipContext tooltipContext, TooltipFlag flag, boolean alt, boolean ctrl,
                          StyleDef style, RuleSet rules, String template) {}
