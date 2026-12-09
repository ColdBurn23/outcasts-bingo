package com.clanbingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns game events into tile progress. Has no RuneLite dependencies so it can be unit tested.
 * Every method returns the tiles it just completed, so the plugin can announce them.
 */
public class ProgressTracker
{
	// "Your Zulrah kill count is: 12." / "Your completed Chambers of Xeric count is: 5." /
	// "Your subdued Wintertodt count is: 3." / "Your Barrows chest count is: 40." / "Your Gauntlet completion count is: 2."
	private static final Pattern KC = Pattern.compile(
		"^Your (?:completed |subdued )?(.+?)(?: kill| chest| completion| success| harvest)? count is: ?([\\d,]+)");
	// "You have completed 12 hard Treasure Trails."
	private static final Pattern CLUE = Pattern.compile("^You have completed [\\d,]+ (\\w+) Treasure Trails?");

	private final TaskLibrary library;

	public ProgressTracker(TaskLibrary library)
	{
		this.library = library;
	}

	/** Pulls the boss / activity name out of a kill count message, or null. */
	static String parseKcName(String message)
	{
		Matcher m = KC.matcher(message);
		if (m.find())
		{
			return m.group(1).trim();
		}
		m = CLUE.matcher(message);
		if (m.find())
		{
			return m.group(1) + " Treasure Trails";
		}
		return null;
	}

	/** Lower case, without a leading "the ", so "The Leviathan" matches "Leviathan". */
	static String normalizeName(String name)
	{
		if (name == null)
		{
			return null;
		}
		String n = name.toLowerCase(Locale.ROOT).trim();
		return n.startsWith("the ") ? n.substring(4) : n;
	}

	public List<Tile> onChatMessage(Board board, String message)
	{
		List<Tile> done = new ArrayList<>();
		String kcName = normalizeName(parseKcName(message));
		String lowerMsg = message.toLowerCase(Locale.ROOT);
		for (Tile tile : board.getTiles())
		{
			BingoTask task = active(tile);
			if (task == null)
			{
				continue;
			}
			if (task.getType() == TaskType.KC && kcName != null)
			{
				for (String target : task.getTargets())
				{
					if (kcName.startsWith(normalizeName(target)))
					{
						add(tile, task, 1, done);
						break;
					}
				}
			}
			else if (task.getType() == TaskType.CHAT)
			{
				for (String target : task.getTargets())
				{
					if (lowerMsg.contains(target.toLowerCase(Locale.ROOT)))
					{
						add(tile, task, 1, done);
						break;
					}
				}
			}
		}
		return done;
	}

	public List<Tile> onItem(Board board, String itemName, int quantity)
	{
		List<Tile> done = new ArrayList<>();
		for (Tile tile : board.getTiles())
		{
			BingoTask task = active(tile);
			if (task == null || task.getType() != TaskType.DROP)
			{
				continue;
			}
			for (String target : task.getTargets())
			{
				if (target.equalsIgnoreCase(itemName))
				{
					// Stackable "x100" style tasks count quantity; single-item tasks count each drop once.
					add(tile, task, task.getAmount() > 1 ? quantity : 1, done);
					break;
				}
			}
		}
		return done;
	}

	public List<Tile> onXp(Board board, String skill, long gained)
	{
		List<Tile> done = new ArrayList<>();
		if (gained <= 0)
		{
			return done;
		}
		for (Tile tile : board.getTiles())
		{
			BingoTask task = active(tile);
			if (task != null && task.getType() == TaskType.XP && task.getTargets().contains(skill))
			{
				add(tile, task, gained, done);
			}
		}
		return done;
	}

	private BingoTask active(Tile tile)
	{
		if (tile.getTaskId() == null || tile.isCompleted())
		{
			return null;
		}
		return library.get(tile.getTaskId());
	}

	private static void add(Tile tile, BingoTask task, long amount, List<Tile> done)
	{
		tile.setProgress(Math.min(task.getAmount(), tile.getProgress() + amount));
		if (tile.getProgress() >= task.getAmount())
		{
			tile.setCompleted(true);
			tile.setCompletedAt(System.currentTimeMillis());
			done.add(tile);
		}
	}
}
