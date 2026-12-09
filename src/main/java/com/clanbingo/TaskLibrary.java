package com.clanbingo;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The built-in list of bingo tasks, loaded from tasks.json. */
public class TaskLibrary
{
	private final List<BingoTask> tasks;
	private final Map<String, BingoTask> byId = new LinkedHashMap<>();

	public TaskLibrary(List<BingoTask> tasks)
	{
		this.tasks = Collections.unmodifiableList(new ArrayList<>(tasks));
		for (BingoTask t : tasks)
		{
			byId.put(t.getId(), t);
		}
	}

	public static TaskLibrary load(Gson gson) throws IOException
	{
		try (InputStream in = TaskLibrary.class.getResourceAsStream("tasks.json"))
		{
			if (in == null)
			{
				throw new IOException("tasks.json is missing");
			}
			Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8);
			List<BingoTask> list = gson.fromJson(reader, new TypeToken<List<BingoTask>>()
			{
			}.getType());
			return new TaskLibrary(list);
		}
	}

	public List<BingoTask> all()
	{
		return tasks;
	}

	public BingoTask get(String id)
	{
		return id == null ? null : byId.get(id);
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
