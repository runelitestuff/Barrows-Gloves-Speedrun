package com.barrowsgloves;

import java.awt.Color;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(BarrowsGlovesConfig.GROUP)
public interface BarrowsGlovesConfig extends Config
{
	String GROUP = "barrowsglovesroute";

	@ConfigItem(
		keyName = "highlightBank",
		name = "Highlight bank items",
		description = "Outline the items you still need to withdraw for the current trip",
		position = 1
	)
	default boolean highlightBank()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "highlightColor",
		name = "Highlight colour",
		description = "Outline colour for items to withdraw",
		position = 2
	)
	default Color highlightColor()
	{
		return new Color(255, 200, 0, 220);
	}

	@ConfigItem(
		keyName = "warnOnBankClose",
		name = "Warn about missing items",
		description = "When you close the bank, list anything still missing for the current trip in chat",
		position = 3
	)
	default boolean warnOnBankClose()
	{
		return true;
	}
}
