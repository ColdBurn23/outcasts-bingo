package com.clanbingo;

/** How a task's progress is detected. */
public enum TaskType
{
	/** Kill / completion count messages, e.g. "Your Zulrah kill count is: 12." */
	KC,
	/** Loot received from NPCs, raids, chests and clue caskets. */
	DROP,
	/** Experience gained in a skill (or "Overall"). */
	XP,
	/** A game message containing any of the target texts. */
	CHAT,
	/** Ticked off by hand. */
	MANUAL
}
