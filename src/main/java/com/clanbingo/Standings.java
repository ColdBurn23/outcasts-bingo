package com.clanbingo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;

/** Works out every team's board, points and ranking from a {@link LiveState}. No RuneLite dependencies. */
public final class Standings
{
	public static final int POINTS_PER_SQUARE = 1;
	public static final int POINTS_PER_LINE = 5;
	public static final int POINTS_FULL_BOARD = 25;

	private Standings()
	{
	}

	@Data
	public static class Square
	{
		private int index;
		private String taskId;
		private BingoTask task;
		private long progress;
		/** Player name to their progress, biggest first. */
		private Map<String, Long> contributors = new LinkedHashMap<>();
		private LiveState.Mark mark;
		private boolean completed;

		public boolean isEmpty()
		{
			return task == null;
		}

		public boolean isPending()
		{
			return !completed && mark != null && !mark.approved();
		}

		public String topContributor()
		{
			return contributors.isEmpty() ? null : contributors.keySet().iterator().next();
		}
	}

	@Data
	public static class TeamResult
	{
		private String key;
		private String name;
		private String color;
		private List<String> members = new ArrayList<>();
		private List<Square> squares = new ArrayList<>();
		private int done;
		private int lines;
		private boolean fullBoard;
		private int points;
		private int wildcardsLeft;
		private int rank;
	}

	public static List<TeamResult> compute(TaskLibrary library, LiveState state)
	{
		Board board = state.getBoard();
		List<TeamResult> out = new ArrayList<>();
		if (board == null)
		{
			return out;
		}
		for (Map.Entry<String, LiveState.Team> e : state.getTeams().entrySet())
		{
			TeamResult t = new TeamResult();
			t.key = e.getKey();
			t.name = e.getValue() != null && e.getValue().getName() != null ? e.getValue().getName() : e.getKey();
			t.color = e.getValue() != null ? e.getValue().getColor() : null;
			for (Map.Entry<String, String> m : state.getMembers().entrySet())
			{
				if (t.key.equals(m.getValue()))
				{
					t.members.add(m.getKey());
				}
			}
			Map<String, LiveState.Mark> marks = state.getMarks().get(t.key);
			for (int i = 0; i < board.getTasks().size(); i++)
			{
				Square s = new Square();
				s.index = i;
				s.taskId = board.taskAt(i);
				s.task = library.get(s.taskId);
				if (s.task != null)
				{
					String tk = LiveState.key(s.taskId);
					List<Map.Entry<String, Long>> parts = new ArrayList<>();
					long total = 0;
					for (String player : t.members)
					{
						Map<String, Long> p = state.getProgress().get(player);
						Long v = p == null ? null : p.get(tk);
						if (v != null && v > 0)
						{
							parts.add(new java.util.AbstractMap.SimpleEntry<>(player, v));
							total += v;
						}
					}
					parts.sort(Map.Entry.<String, Long>comparingByValue().reversed());
					for (Map.Entry<String, Long> p : parts)
					{
						s.contributors.put(p.getKey(), p.getValue());
					}
					s.mark = marks == null ? null : marks.get(tk);
					s.completed = total >= s.task.getAmount() || (s.mark != null && s.mark.approved());
					s.progress = s.completed ? s.task.getAmount() : Math.min(total, s.task.getAmount());
					if (s.completed)
					{
						t.done++;
					}
				}
				t.squares.add(s);
			}
			t.lines = countLines(t.squares, board.getSize());
			int filled = 0;
			for (Square s : t.squares)
			{
				filled += s.isEmpty() ? 0 : 1;
			}
			t.fullBoard = filled == board.getTasks().size() && t.done == filled && filled > 0;
			t.points = t.done * POINTS_PER_SQUARE + t.lines * POINTS_PER_LINE + (t.fullBoard ? POINTS_FULL_BOARD : 0);
			t.wildcardsLeft = state.wildcardsLeft(t.key);
			out.add(t);
		}
		List<TeamResult> ranked = new ArrayList<>(out);
		ranked.sort(Comparator.comparingInt(TeamResult::getPoints).reversed());
		for (int i = 0; i < ranked.size(); i++)
		{
			TeamResult r = ranked.get(i);
			r.rank = i > 0 && ranked.get(i - 1).points == r.points ? ranked.get(i - 1).rank : i + 1;
		}
		return out;
	}

	/** Full rows, columns and diagonals. */
	static int countLines(List<Square> squares, int size)
	{
		int lines = 0;
		for (int i = 0; i < size; i++)
		{
			boolean row = true;
			boolean col = true;
			for (int j = 0; j < size; j++)
			{
				row &= done(squares, i * size + j);
				col &= done(squares, j * size + i);
			}
			lines += (row ? 1 : 0) + (col ? 1 : 0);
		}
		boolean d1 = true;
		boolean d2 = true;
		for (int i = 0; i < size; i++)
		{
			d1 &= done(squares, i * size + i);
			d2 &= done(squares, i * size + size - 1 - i);
		}
		return lines + (d1 ? 1 : 0) + (d2 ? 1 : 0);
	}

	private static boolean done(List<Square> squares, int i)
	{
		return i < squares.size() && squares.get(i).completed;
	}

	public static TeamResult find(List<TeamResult> results, String teamKey)
	{
		for (TeamResult r : results)
		{
			if (r.key.equals(teamKey))
			{
				return r;
			}
		}
		return null;
	}

	/** What changed between two computes, as clan chat lines. */
	public static List<String> announcements(List<TeamResult> before, List<TeamResult> after)
	{
		List<String> out = new ArrayList<>();
		if (before == null)
		{
			return out;
		}
		for (TeamResult a : after)
		{
			TeamResult b = find(before, a.key);
			if (b == null || b.squares.size() != a.squares.size())
			{
				continue;
			}
			for (int i = 0; i < a.squares.size(); i++)
			{
				Square sa = a.squares.get(i);
				Square sb = b.squares.get(i);
				if (sa.completed && !sb.completed && sa.task != null && java.util.Objects.equals(sa.taskId, sb.taskId))
				{
					String who = sa.mark != null && sa.mark.approved() ? sa.mark.getBy() : sa.topContributor();
					String how = sa.mark != null && sa.mark.isWildcard() ? " with a pet wildcard" : "";
					out.add((who != null ? who + " (" + a.name + ")" : a.name) + " completed " + sa.task.getName() + how + "!");
				}
			}
			if (a.lines > b.lines)
			{
				int n = a.lines - b.lines;
				out.add(a.name + " got " + (n == 1 ? "a BINGO" : n + " BINGOs") + "! (+" + n * POINTS_PER_LINE + " pts)");
			}
			if (a.fullBoard && !b.fullBoard)
			{
				out.add(a.name + " finished the whole board! (+" + POINTS_FULL_BOARD + " pts)");
			}
			if (a.wildcardsLeft > b.wildcardsLeft)
			{
				out.add(a.name + " got a pet! That's a wildcard square.");
			}
		}
		return out;
	}
}
