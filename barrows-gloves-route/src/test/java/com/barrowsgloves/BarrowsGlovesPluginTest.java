package com.barrowsgloves;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

/** Launches RuneLite with this plugin loaded (gradle run). */
public class BarrowsGlovesPluginTest
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(BarrowsGlovesPlugin.class);
		RuneLite.main(args);
	}
}
