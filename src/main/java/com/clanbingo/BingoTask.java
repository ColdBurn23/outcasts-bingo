package com.clanbingo;

import java.util.Collections;
import java.util.List;
import lombok.Data;

/** One bingo task, from tasks.json or built by the custom task maker. */
@Data
public class BingoTask
{
	private String id;
	private String name;
	private String category;
	private TaskType type;
	private List<String> targets = Collections.emptyList();
	private long amount = 1;
	/** Item whose picture is shown on the square, or null. */
	private Integer iconItemId;
	/** Skill whose icon is shown on the square (e.g. "Fishing"), or null. */
	private String skillIcon;

	public long getAmount()
	{
		return Math.max(1, amount);
	}

	public List<String> getTargets()
	{
		return targets == null ? Collections.emptyList() : targets;
	}
}
