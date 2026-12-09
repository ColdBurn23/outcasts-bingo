package com.clanbingo;

import com.google.gson.Gson;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Share codes.
 * <ul>
 * <li>BINGO2:... is a board layout and rules, for playing on your own.</li>
 * <li>BINGOLIVE:... joins a live board: it holds the database address and the board id.</li>
 * </ul>
 */
public final class BoardCodec
{
	static final String BOARD_PREFIX = "BINGO2:";
	static final String LIVE_PREFIX = "BINGOLIVE:";

	private BoardCodec()
	{
	}

	public static String exportBoard(Gson gson, Board board)
	{
		return BOARD_PREFIX + encode(gson.toJson(board));
	}

	public static String exportLive(String serverUrl, String boardId)
	{
		return LIVE_PREFIX + encode(serverUrl + "|" + boardId);
	}

	public static boolean isLiveCode(String code)
	{
		return code != null && code.trim().startsWith(LIVE_PREFIX);
	}

	/** Returns {serverUrl, boardId}. */
	public static String[] parseLive(String code)
	{
		String[] p = decode(code.trim().substring(LIVE_PREFIX.length())).split("\\|", 2);
		if (p.length != 2 || LiveClient.cleanBaseUrl(p[0]) == null || !p[1].matches("[A-Za-z0-9_-]{4,40}"))
		{
			throw new IllegalArgumentException("The board code is damaged. Copy it again.");
		}
		return new String[]{LiveClient.cleanBaseUrl(p[0]), p[1]};
	}

	/** Reads a board code. Throws IllegalArgumentException if the code is bad. */
	public static Board parseBoard(Gson gson, TaskLibrary library, String code)
	{
		String c = code == null ? "" : code.trim();
		if (!c.startsWith(BOARD_PREFIX))
		{
			throw new IllegalArgumentException("That isn't an Outcasts Bingo board code.");
		}
		Board b;
		try
		{
			b = gson.fromJson(decode(c.substring(BOARD_PREFIX.length())), Board.class);
		}
		catch (RuntimeException e)
		{
			throw new IllegalArgumentException("The board code is damaged. Copy it again.");
		}
		if (b == null || b.getTasks() == null)
		{
			throw new IllegalArgumentException("The board code is damaged. Copy it again.");
		}
		b.normalize();
		for (int i = 0; i < b.getTasks().size(); i++)
		{
			if (library.get(b.getTasks().get(i)) == null)
			{
				b.setTaskAt(i, null);
			}
		}
		return b;
	}

	private static String encode(String s)
	{
		return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));
	}

	private static String decode(String s)
	{
		try
		{
			return new String(Base64.getUrlDecoder().decode(s.trim()), StandardCharsets.UTF_8);
		}
		catch (IllegalArgumentException e)
		{
			throw new IllegalArgumentException("The board code is damaged. Copy it again.");
		}
	}
}
