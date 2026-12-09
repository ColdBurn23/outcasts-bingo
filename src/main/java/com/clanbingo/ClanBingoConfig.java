package com.clanbingo;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;

@ConfigGroup(ClanBingoConfig.GROUP)
public interface ClanBingoConfig extends Config
{
	String GROUP = "outcastsbingo";
	String SAVE_KEY = "save";
	String SERVER_KEY = "serverUrl";

	@ConfigSection(
		name = "Live board",
		description = "Share one board with your clan in real time",
		position = 10
	)
	String liveSection = "live";

	@ConfigItem(
		keyName = "liveSync",
		name = "Live board sync",
		description = "Send your bingo progress and proof screenshots to your clan's database, and show everyone's progress",
		warning = "This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers",
		section = liveSection,
		position = 11
	)
	default boolean liveSync()
	{
		return false;
	}

	@ConfigItem(
		keyName = SERVER_KEY,
		name = "Database URL",
		description = "Your clan's Firebase Realtime Database address, e.g. https://outcasts-default-rtdb.firebaseio.com."
			+ " Joining with a live board code fills this in.",
		section = liveSection,
		position = 12
	)
	default String serverUrl()
	{
		return "";
	}

	@ConfigItem(
		keyName = "clanChat",
		name = "Clan chat announcements",
		description = "Show [Bingo] lines in your clan chat tab when squares, lines and pets happen",
		position = 1
	)
	default boolean clanChat()
	{
		return true;
	}

	@ConfigItem(
		keyName = "notify",
		name = "Notify on completion",
		description = "Send a RuneLite notification when your team finishes a square",
		position = 2
	)
	default boolean notifyOnComplete()
	{
		return true;
	}

	@ConfigItem(
		keyName = "proofScreenshots",
		name = "Proof screenshots",
		description = "Take a screenshot when you finish a square or tick one off, so the host can check it."
			+ " On a live board it is uploaded with the square.",
		position = 3
	)
	default boolean proofScreenshots()
	{
		return true;
	}
}
