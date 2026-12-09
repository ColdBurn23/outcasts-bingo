package com.clanbingo;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** A square bingo board. Saved as JSON in the RuneLite config. */
@Data
public class Board
{
	public static final int MIN_SIZE = 3;
	public static final int MAX_SIZE = 7;

	private String name = "Clan Bingo";
	private int size;
	private List<Tile> tiles = new ArrayList<>();

	public static Board create(String name, int size)
	{
		Board b = new Board();
		b.name = name;
		b.resize(size);
		return b;
	}

	/** Changes the board size, keeping tiles whose row and column still fit. */
	public void resize(int newSize)
	{
		newSize = Math.max(MIN_SIZE, Math.min(MAX_SIZE, newSize));
		List<Tile> next = new ArrayList<>();
		for (int r = 0; r < newSize; r++)
		{
			for (int c = 0; c < newSize; c++)
			{
				Tile old = (r < size && c < size && r * size + c < tiles.size()) ? tiles.get(r * size + c) : null;
				next.add(old != null ? old : new Tile());
			}
		}
		size = newSize;
		tiles = next;
	}

	/** Fixes up a board loaded from JSON so it always has size*size tiles. */
	public void normalize()
	{
		if (tiles == null)
		{
			tiles = new ArrayList<>();
		}
		int s = size;
		size = Math.min(s, (int) Math.sqrt(tiles.size()));
		resize(s);
	}

	public int completedCount()
	{
		int n = 0;
		for (Tile t : tiles)
		{
			if (t.getTaskId() != null && t.isCompleted())
			{
				n++;
			}
		}
		return n;
	}

	/** Number of full rows, columns and diagonals. */
	public int lineCount()
	{
		int lines = 0;
		for (int i = 0; i < size; i++)
		{
			boolean row = true;
			boolean col = true;
			for (int j = 0; j < size; j++)
			{
				row &= done(i, j);
				col &= done(j, i);
			}
			lines += (row ? 1 : 0) + (col ? 1 : 0);
		}
		boolean d1 = true;
		boolean d2 = true;
		for (int i = 0; i < size; i++)
		{
			d1 &= done(i, i);
			d2 &= done(i, size - 1 - i);
		}
		return lines + (d1 ? 1 : 0) + (d2 ? 1 : 0);
	}

	private boolean done(int r, int c)
	{
		Tile t = tiles.get(r * size + c);
		return t.getTaskId() != null && t.isCompleted();
	}
}
