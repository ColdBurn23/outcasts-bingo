package com.clanbingo;

import lombok.Data;

/** One square on the board. An empty tile has a null taskId. */
@Data
public class Tile
{
	private String taskId;
	private long progress;
	private boolean completed;
	private long completedAt;

	void clear()
	{
		taskId = null;
		progress = 0;
		completed = false;
		completedAt = 0;
	}
}
