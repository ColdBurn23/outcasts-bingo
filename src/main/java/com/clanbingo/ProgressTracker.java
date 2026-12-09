package com.clanbingo;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns game events into your own progress on the board's tasks. Has no RuneLite dependencies so it can be unit tested.
 * Every method returns the ids of tasks whose progress went up.
 */
public class ProgressTracker
{
	// "Your Zulrah kill count is: 12." / "Your completed Chambers of Xeric count is: 5." /
	// "Your subdued Wintertodt count is: 3." / "Your Barrows chest count is: 40." / "Your Gauntlet completion count is: 2."
	private static final Pattern KC = Pattern.compile(
		"^Your (?:completed |subdued )?(.+?)(?: kill| chest| completion| success| harvest)? count is: ?([\\d,]+)");
	// "You have completed 12 hard Treasure Trails."
	private static final Pattern CLUE = Pattern.compile("^You have completed [\\d,]+ (\\w+) Treasure Trails?");

	/** Game messages that mean you got a pet. */
	static final String[] PET_MESSAGES = {
		"You have a funny feeling like you",
		"You feel something weird sneaking into your backpack",
	};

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

	public static boolean isPetMessage(String message)
	{
		for (String p : PET_MESSAGES)
		{
			if (message.contains(p))
			{
				return true;
			}
		}
		return false;
	}

	public Set<String> onChatMessage(Board board, Map<String, Long> mine, String message)
	{
		Set<String> changed = new LinkedHashSet<>();
		String kcName = normalizeName(parseKcName(message));
		String lowerMsg = message.toLowerCase(Locale.ROOT);
		for (String id : board.getTasks())
		{
			BingoTask task = library.get(id);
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
						add(mine, task, 1, changed);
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
						add(mine, task, 1, changed);
						break;
					}
				}
			}
		}
		return changed;
	}

	public Set<String> onItem(Board board, Map<String, Long> mine, String itemName, int quantity)
	{
		Set<String> changed = new LinkedHashSet<>();
		for (String id : board.getTasks())
		{
			BingoTask task = library.get(id);
			if (task == null || task.getType() != TaskType.DROP)
			{
				continue;
			}
			for (String target : task.getTargets())
			{
				if (target.equalsIgnoreCase(itemName))
				{
					// Stackable "x100" style tasks count quantity; others count each drop once.
					boolean stackTask = task.getTargets().size() == 1 && task.getAmount() > 1;
					add(mine, task, stackTask ? quantity : 1, changed);
					break;
				}
			}
		}
		return changed;
	}

	public Set<String> onXp(Board board, Map<String, Long> mine, String skill, long gained)
	{
		Set<String> changed = new LinkedHashSet<>();
		if (gained <= 0)
		{
			return changed;
		}
		for (String id : board.getTasks())
		{
			BingoTask task = library.get(id);
			if (task != null && task.getType() == TaskType.XP && task.getTargets().contains(skill))
			{
				add(mine, task, gained, changed);
			}
		}
		return changed;
	}

	private static void add(Map<String, Long> mine, BingoTask task, long amount, Set<String> changed)
	{
		long before = mine.getOrDefault(task.getId(), 0L);
		long after = Math.min(task.getAmount(), before + amount);
		if (after != before)
		{
			mine.put(task.getId(), after);
			changed.add(task.getId());
		}
	}
}
