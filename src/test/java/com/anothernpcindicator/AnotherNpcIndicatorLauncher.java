package com.anothernpcindicator;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public class AnotherNpcIndicatorLauncher
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(AnotherNpcIndicatorPlugin.class);
		RuneLite.main(args);
	}
}
