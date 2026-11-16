package com.flipassistant;

import com.flipassistant.controller.FlipAssistantPlugin;
import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public class FlipAssistantPluginTest
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(FlipAssistantPlugin.class);
		RuneLite.main(args);
	}
}