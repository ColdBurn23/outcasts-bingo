package com.clanbingo;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** The built-in tasks and bosses, plus tasks made with the custom task maker. */
public class TaskLibrary
{
	/** Custom task ids look like custom|KC|Vorkath|75, custom|DROP|Zulrah|3 or custom|XP|Fishing|500000. */
	static final String CUSTOM = "custom|";

	public static final String[] SKILLS = {"Attack", "Strength", "Defence", "Ranged", "Prayer", "Magic", "Runecraft",
		"Construction", "Hitpoints", "Agility", "Herblore", "Thieving", "Crafting", "Fletching", "Slayer", "Hunter",
		"Mining", "Smithing", "Fishing", "Cooking", "Firemaking", "Woodcutting", "Farming", "Sailing"};

	private final List<BingoTask> tasks;
	private final Map<String, BingoTask> byId = new LinkedHashMap<>();
	private final List<BossInfo> bosses;
	private final Map<String, BingoTask> customCache = new ConcurrentHashMap<>();

	public TaskLibrary(List<BingoTask> tasks, List<BossInfo> bosses)
	{
		this.tasks = Collections.unmodifiableList(new ArrayList<>(tasks));
		this.bosses = Collections.unmodifiableList(new ArrayList<>(bosses));
		for (BingoTask t : tasks)
		{
			byId.put(t.getId(), t);
		}
	}

	public static TaskLibrary load(Gson gson) throws IOException
	{
		List<BingoTask> tasks = read(gson, "tasks.json", new TypeToken<List<BingoTask>>()
		{
		}.getType());
		List<BossInfo> bosses = read(gson, "bosses.json", new TypeToken<List<BossInfo>>()
		{
		}.getType());
		return new TaskLibrary(tasks, bosses);
	}

	private static <T> T read(Gson gson, String file, Type type) throws IOException
	{
		try (InputStream in = TaskLibrary.class.getResourceAsStream(file))
		{
			if (in == null)
			{
				throw new IOException(file + " is missing");
			}
			return gson.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), type);
		}
	}

	public List<BingoTask> all()
	{
		return tasks;
	}

	public List<BossInfo> bosses()
	{
		return bosses;
	}

	/** Looks up a task by id, building custom tasks on the fly. Null if unknown. */
	public BingoTask get(String id)
	{
		if (id == null)
		{
			return null;
		}
		BingoTask t = byId.get(id);
		if (t == null && id.startsWith(CUSTOM))
		{
			t = customCache.computeIfAbsent(id, this::buildCustom);
		}
		return t;
	}

	public static String customKcId(BossInfo boss, long count)
	{
		return CUSTOM + "KC|" + boss.getKcName() + "|" + count;
	}

	public static String customDropId(BossInfo boss, long count)
	{
		return CUSTOM + "DROP|" + boss.getKcName() + "|" + count;
	}

	public static String customXpId(String skill, long xp)
	{
		return CUSTOM + "XP|" + skill + "|" + xp;
	}

	private BingoTask buildCustom(String id)
	{
		String[] p = id.split("\\|");
		if (p.length != 4)
		{
			return null;
		}
		long n;
		try
		{
			n = Long.parseLong(p[3]);
		}
		catch (NumberFormatException e)
		{
			return null;
		}
		if (n < 1)
		{
			return null;
		}
		BingoTask t = new BingoTask();
		t.setId(id);
		t.setAmount(n);
		switch (p[1])
		{
			case "KC":
			case "DROP":
			{
				BossInfo boss = boss(p[2]);
				if (boss == null)
				{
					return null;
				}
				t.setCategory(boss.getCategory());
				t.setIconItemId(boss.getIcon());
				if (p[1].equals("KC"))
				{
					boolean activity = "Raids".equals(boss.getCategory()) || "Minigames".equals(boss.getCategory());
					t.setType(TaskType.KC);
					t.setTargets(Collections.singletonList(boss.getKcName()));
					t.setName((activity ? "Complete " : "Kill ") + boss.getName() + " x" + n);
				}
				else
				{
					if (boss.getUniques().isEmpty())
					{
						return null;
					}
					t.setType(TaskType.DROP);
					t.setTargets(boss.getUniques());
					t.setName("Get " + n + " " + boss.getName() + " unique" + (n == 1 ? "" : "s"));
				}
				return t;
			}
			case "XP":
			{
				String skill = null;
				for (String s : SKILLS)
				{
					if (s.equals(p[2]))
					{
						skill = s;
					}
				}
				if (skill == null)
				{
					return null;
				}
				t.setCategory("Skilling");
				t.setType(TaskType.XP);
				t.setTargets(Collections.singletonList(skill));
				t.setSkillIcon(skill);
				t.setName("Gain " + shortNumber(n) + " " + skill + " XP");
				return t;
			}
			default:
				return null;
		}
	}

	public BossInfo boss(String kcName)
	{
		for (BossInfo b : bosses)
		{
			if (b.getKcName().equals(kcName))
			{
				return b;
			}
		}
		return null;
	}

	/** 1500000 -> "1.5M", 250000 -> "250k". */
	static String shortNumber(long n)
	{
		if (n >= 1_000_000 && n % 100_000 == 0)
		{
			return trim(n / 1_000_000.0) + "M";
		}
		if (n >= 1_000 && n % 1_000 == 0)
		{
			return (n / 1_000) + "k";
		}
		return NumberFormat.getIntegerInstance(Locale.ROOT).format(n);
	}

	private static String trim(double d)
	{
		return d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d);
	}

	public List<String> categories()
	{
		Set<String> cats = new LinkedHashSet<>();
		for (BingoTask t : tasks)
		{
			cats.add(t.getCategory());
		}
		return new ArrayList<>(cats);
	}

	/** Tasks in the category (or all, if null) whose name contains every word of the query. */
	public List<BingoTask> search(String query, String category)
	{
		String[] words = query == null ? new String[0] : query.toLowerCase(Locale.ROOT).trim().split("\\s+");
		List<BingoTask> out = new ArrayList<>();
		for (BingoTask t : tasks)
		{
			if (category != null && !category.equals(t.getCategory()))
			{
				continue;
			}
			String hay = (t.getName() + " " + String.join(" ", t.getTargets())).toLowerCase(Locale.ROOT);
			boolean ok = true;
			for (String w : words)
			{
				if (!w.isEmpty() && !hay.contains(w))
				{
					ok = false;
					break;
				}
			}
			if (ok)
			{
				out.add(t);
			}
		}
		return out;
	}
}
