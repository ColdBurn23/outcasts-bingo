package com.clanbingo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.google.gson.Gson;
import java.util.HashSet;
import java.util.Set;
import org.junit.Before;
import org.junit.Test;

public class ProgressTrackerTest
{
	private final Gson gson = new Gson();
	private TaskLibrary library;
	private ProgressTracker tracker;

	@Before
	public void setUp() throws Exception
	{
		library = TaskLibrary.load(gson);
		tracker = new ProgressTracker(library);
	}

	@Test
	public void libraryHasAbout500UniqueTasks()
	{
		assertTrue(library.all().size() >= 500);
		Set<String> ids = new HashSet<>();
		for (BingoTask t : library.all())
		{
			assertTrue("duplicate " + t.getId(), ids.add(t.getId()));
			assertTrue(t.getName(), t.getType() != null);
		}
	}

	@Test
	public void parsesKillCountMessages()
	{
		assertEquals("Zulrah", ProgressTracker.parseKcName("Your Zulrah kill count is: 12."));
		assertEquals("Chambers of Xeric", ProgressTracker.parseKcName("Your completed Chambers of Xeric count is: 5."));
		assertEquals("Wintertodt", ProgressTracker.parseKcName("Your subdued Wintertodt count is: 3."));
		assertEquals("Barrows", ProgressTracker.parseKcName("Your Barrows chest count is: 40."));
		assertEquals("Corrupted Gauntlet", ProgressTracker.parseKcName("Your Corrupted Gauntlet completion count is: 2."));
		assertEquals("Lunar Chest", ProgressTracker.parseKcName("Your Lunar Chest count is: 9."));
		assertEquals("hard Treasure Trails", ProgressTracker.parseKcName("You have completed 12 hard Treasure Trails."));
		assertNull(ProgressTracker.parseKcName("You eat the shark."));
	}

	@Test
	public void killCountCompletesTile()
	{
		Board b = boardWith("kill-zulrah-x50");
		for (int i = 0; i < 49; i++)
		{
			assertTrue(tracker.onChatMessage(b, "Your Zulrah kill count is: " + i + ".").isEmpty());
		}
		assertEquals(1, tracker.onChatMessage(b, "Your Zulrah kill count is: 50.").size());
		assertTrue(b.getTiles().get(0).isCompleted());
	}

	@Test
	public void gauntletDoesNotCountCorrupted()
	{
		Board b = boardWith("complete-the-gauntlet-x5");
		tracker.onChatMessage(b, "Your Corrupted Gauntlet completion count is: 2.");
		assertEquals(0, b.getTiles().get(0).getProgress());
		tracker.onChatMessage(b, "Your Gauntlet completion count is: 2.");
		assertEquals(1, b.getTiles().get(0).getProgress());
	}

	@Test
	public void theLeviathanMatchesWithoutThe()
	{
		Board b = boardWith("kill-the-leviathan-x25");
		tracker.onChatMessage(b, "Your Leviathan kill count is: 1.");
		assertEquals(1, b.getTiles().get(0).getProgress());
	}

	@Test
	public void dropCompletesTile()
	{
		Board b = boardWith("get-tanzanite-fang");
		assertTrue(tracker.onItem(b, "Zulrah's scales", 500).isEmpty());
		assertEquals(1, tracker.onItem(b, "Tanzanite fang", 1).size());
	}

	@Test
	public void xpAddsUp()
	{
		Board b = boardWith("gain-100k-fishing-xp");
		tracker.onXp(b, "Fishing", 60_000);
		assertFalse(b.getTiles().get(0).isCompleted());
		tracker.onXp(b, "Fishing", 50_000);
		assertTrue(b.getTiles().get(0).isCompleted());
		assertEquals(100_000, b.getTiles().get(0).getProgress());
	}

	@Test
	public void boardCodeRoundTrips()
	{
		Board b = boardWith("get-tanzanite-fang");
		b.getTiles().get(0).setProgress(1);
		Board copy = BoardCodec.parse(gson, library, BoardCodec.export(gson, b));
		assertEquals(5, copy.getSize());
		assertEquals("get-tanzanite-fang", copy.getTiles().get(0).getTaskId());
		assertEquals(0, copy.getTiles().get(0).getProgress());
	}

	@Test(expected = IllegalArgumentException.class)
	public void badCodeIsRejected()
	{
		BoardCodec.parse(gson, library, "hello");
	}

	@Test
	public void countsLines()
	{
		Board b = Board.create("t", 3);
		for (int i = 0; i < 3; i++)
		{
			b.getTiles().get(i).setTaskId("x" + i);
			b.getTiles().get(i).setCompleted(true);
		}
		assertEquals(1, b.lineCount());
	}

	private Board boardWith(String taskId)
	{
		assertTrue("missing task " + taskId, library.get(taskId) != null);
		Board b = Board.create("t", 5);
		b.getTiles().get(0).setTaskId(taskId);
		return b;
	}
}
