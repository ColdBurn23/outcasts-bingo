package com.clanbingo;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(ClanBingoConfig.GROUP)
public interface ClanBingoConfig extends Config
{
	String GROUP = "clanbingo";
	String BOARD_KEY = "board";

	@ConfigItem(
		keyName = "announce",
		name = "Chat message on completion",
		description = "Show a chat message when you finish a bingo tile",
		position = 1
	)
	default boolean announce()
	{
		return true;
	}

	@ConfigItem(
		keyName = "notify",
		name = "Notify on completion",
		description = "Send a RuneLite notification when you finish a bingo tile",
		position = 2
	)
	default boolean notifyOnComplete()
	{
		return true;
	}
}
