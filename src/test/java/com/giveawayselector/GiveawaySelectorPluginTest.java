package com.giveawayselector;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public class GiveawaySelectorPluginTest
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(GiveawaySelectorPlugin.class);
		RuneLite.main(args);
	}
}
