package com.clanbingo;

import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Data;

/**
 * Everything about one bingo, as stored on the server (or kept on this computer when not live):
 * <pre>
 * boards/{id}/board                         layout and rules (host writes)
 * boards/{id}/host                          host's player name
 * boards/{id}/teams/{team}                  {name, color}
 * boards/{id}/members/{player}              team key
 * boards/{id}/progress/{player}/{task}      that player's progress on a task (only they write it)
 * boards/{id}/marks/{team}/{task}           a square ticked by hand or with a wildcard, waiting for or approved by the host
 * boards/{id}/wildcards/{team}/{id}         pet wildcards
 * proofs/{id}/{team}/{task}                 screenshot (kept apart so the board stays small to download)
 * </pre>
 * Keys are made safe with {@link #key(String)}.
 */
@Data
public class LiveState
{
	private Board board;
	private String host;
	private Map<String, Team> teams = new LinkedHashMap<>();
	private Map<String, String> members = new LinkedHashMap<>();
	private Map<String, Map<String, Long>> progress = new LinkedHashMap<>();
	private Map<String, Map<String, Mark>> marks = new LinkedHashMap<>();
	private Map<String, Map<String, Wildcard>> wildcards = new LinkedHashMap<>();

	@Data
	public static class Team
	{
		private String name;
		private String color;

		public Team()
		{
		}

		public Team(String name, String color)
		{
			this.name = name;
			this.color = color;
		}
	}

	@Data
	public static class Mark
	{
		public static final String PENDING = "pending";
		public static final String APPROVED = "approved";

		private String taskId;
		private String by;
		private long at;
		private String status = PENDING;
		private boolean wildcard;

		public boolean approved()
		{
			return APPROVED.equals(status);
		}
	}

	@Data
	public static class Wildcard
	{
		private String by;
		private long at;
		private String usedOn;
	}

	/** Firebase keys can't contain . # $ [ ] / and must not be empty. */
	public static String key(String s)
	{
		if (s == null || s.isEmpty())
		{
			return "_";
		}
		return s.replaceAll("[.#$\\[\\]/\\x00-\\x1f\\x7f]", "_");
	}

	/** Fills in any maps Gson left null. */
	public LiveState normalize()
	{
		if (teams == null)
		{
			teams = new LinkedHashMap<>();
		}
		if (members == null)
		{
			members = new LinkedHashMap<>();
		}
		if (progress == null)
		{
			progress = new LinkedHashMap<>();
		}
		if (marks == null)
		{
			marks = new LinkedHashMap<>();
		}
		if (wildcards == null)
		{
			wildcards = new LinkedHashMap<>();
		}
		if (board != null)
		{
			board.normalize();
		}
		return this;
	}

	public String teamOf(String player)
	{
		return player == null ? null : members.get(key(player));
	}

	public boolean isHost(String player)
	{
		return player != null && host != null && key(host).equals(key(player));
	}

	public int wildcardsLeft(String team)
	{
		int n = 0;
		Map<String, Wildcard> w = wildcards.get(team);
		if (w != null)
		{
			for (Wildcard c : w.values())
			{
				if (c != null && c.getUsedOn() == null)
				{
					n++;
				}
			}
		}
		return n;
	}
}
