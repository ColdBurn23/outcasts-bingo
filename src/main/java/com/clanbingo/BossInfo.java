package com.clanbingo;

import java.util.Collections;
import java.util.List;
import lombok.Data;

/** A boss (or raid / minigame) the custom task maker can use. Loaded from bosses.json. */
@Data
public class BossInfo
{
	/** Name as it appears in the kill count message. */
	private String kcName;
	/** Name shown to players. */
	private String name;
	private String category;
	/** Item id of the boss's pet (or a signature item). */
	private Integer icon;
	private List<String> uniques = Collections.emptyList();

	public List<String> getUniques()
	{
		return uniques == null ? Collections.emptyList() : uniques;
	}

	@Override
	public String toString()
	{
		return name;
	}
}
