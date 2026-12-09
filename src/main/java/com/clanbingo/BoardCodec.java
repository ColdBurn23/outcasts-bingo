package com.clanbingo;

import com.google.gson.Gson;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Turns a board layout into a short text code clan members can paste into their own plugin.
 * Only the layout is shared (name, size, task ids), never anyone's progress.
 */
public final class BoardCodec
{
	private static final String PREFIX = "BINGO1:";

	private BoardCodec()
	{
	}

	private static class Layout
	{
		String n;
		int s;
		List<String> t;
	}

	public static String export(Gson gson, Board board)
	{
		Layout l = new Layout();
		l.n = board.getName();
		l.s = board.getSize();
		l.t = new ArrayList<>();
		for (Tile tile : board.getTiles())
		{
			l.t.add(tile.getTaskId());
		}
		return PREFIX + Base64.getUrlEncoder().withoutPadding()
			.encodeToString(gson.toJson(l).getBytes(StandardCharsets.UTF_8));
	}

	/** Builds a fresh board (no progress) from a code. Throws IllegalArgumentException if the code is bad. */
	public static Board parse(Gson gson, TaskLibrary library, String code)
	{
		String c = code == null ? "" : code.trim();
		if (!c.startsWith(PREFIX))
		{
			throw new IllegalArgumentException("That isn't a Clan Bingo board code.");
		}
		Layout l;
		try
		{
			String json = new String(Base64.getUrlDecoder().decode(c.substring(PREFIX.length())), StandardCharsets.UTF_8);
			l = gson.fromJson(json, Layout.class);
		}
		catch (RuntimeException e)
		{
			throw new IllegalArgumentException("The board code is damaged. Copy it again.");
		}
		if (l == null || l.t == null || l.s < Board.MIN_SIZE || l.s > Board.MAX_SIZE || l.t.size() != l.s * l.s)
		{
			throw new IllegalArgumentException("The board code is damaged. Copy it again.");
		}
		Board b = Board.create(l.n == null ? "Clan Bingo" : l.n, l.s);
		for (int i = 0; i < l.t.size(); i++)
		{
			String id = l.t.get(i);
			b.getTiles().get(i).setTaskId(library.get(id) != null ? id : null);
		}
		return b;
	}
}
