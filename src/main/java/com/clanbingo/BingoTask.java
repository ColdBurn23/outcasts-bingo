package com.clanbingo;

import java.util.Collections;
import java.util.List;
import lombok.Data;

/** One entry in the task library. Loaded from tasks.json. */
@Data
public class BingoTask
{
	private String id;
	private String name;
	private String category;
	private TaskType type;
	private List<String> targets = Collections.emptyList();
	private long amount = 1;

	public long getAmount()
	{
		return Math.max(1, amount);
	}

	public List<String> getTargets()
	{
		return targets == null ? Collections.emptyList() : targets;
	}
}
