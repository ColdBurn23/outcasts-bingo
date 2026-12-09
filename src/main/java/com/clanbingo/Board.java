package com.clanbingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lombok.Data;

/**
 * The board layout and its rules. On a live board the host writes this and everyone else reads it.
 */
@Data
public class Board
{
	public static final int MIN_SIZE = 3;
	public static final int MAX_SIZE = 7;

	private String name = "OSRS Outcasts Bingo";
	private int size = 5;
	/**
	 * size*size task ids, row by row. An empty string is an empty square (the database drops nulls from lists,
	 * which would shift the squares).
	 */
	private List<String> tasks = new ArrayList<>();

	/** "gold" or "bond". */
	private String prizeKind = "gold";
	/** Free text, e.g. "100M" or "6". Empty means no prize. */
	private String prizeTotal = "";
	/** 1st, 2nd and 3rd place. */
	private List<String> prizeSplit = new ArrayList<>(Arrays.asList("", "", ""));
	/** Epoch millis, 0 = no limit. */
	private long startMillis;
	private long endMillis;
	private boolean petWildcards = true;

	public static Board create(String name, int size)
	{
		Board b = new Board();
		b.name = name;
		b.size = 0;
		b.resize(size);
		return b;
	}

	/** Changes the size, keeping squares whose row and column still fit. */
	public void resize(int newSize)
	{
		newSize = Math.max(MIN_SIZE, Math.min(MAX_SIZE, newSize));
		List<String> next = new ArrayList<>();
		for (int r = 0; r < newSize; r++)
		{
			for (int c = 0; c < newSize; c++)
			{
				int old = r * size + c;
				String id = r < size && c < size && old < tasks.size() ? tasks.get(old) : null;
				next.add(id == null ? "" : id);
			}
		}
		size = newSize;
		tasks = next;
	}

	/** Fixes up a board read from JSON. */
	public void normalize()
	{
		if (tasks == null)
		{
			tasks = new ArrayList<>();
		}
		if (prizeSplit == null)
		{
			prizeSplit = new ArrayList<>();
		}
		while (prizeSplit.size() < 3)
		{
			prizeSplit.add("");
		}
		int s = Math.max(MIN_SIZE, Math.min(MAX_SIZE, size));
		int have = (int) Math.sqrt(tasks.size());
		size = have;
		resize(s);
	}

	/** The task id on a square, or null if it is empty. */
	public String taskAt(int index)
	{
		String id = index >= 0 && index < tasks.size() ? tasks.get(index) : null;
		return id == null || id.isEmpty() ? null : id;
	}

	public void setTaskAt(int index, String taskId)
	{
		tasks.set(index, taskId == null ? "" : taskId);
	}

	public boolean contains(String taskId)
	{
		return taskId != null && !taskId.isEmpty() && tasks.contains(taskId);
	}

	public boolean hasPrize()
	{
		return prizeTotal != null && !prizeTotal.trim().isEmpty();
	}

	public boolean isBond()
	{
		return "bond".equals(prizeKind);
	}

	/** Has the bingo started (or has no start time)? */
	public boolean started(long now)
	{
		return startMillis <= 0 || now >= startMillis;
	}

	public boolean ended(long now)
	{
		return endMillis > 0 && now >= endMillis;
	}

	/** Do kills, drops and XP count right now? */
	public boolean running(long now)
	{
		return started(now) && !ended(now);
	}
}
