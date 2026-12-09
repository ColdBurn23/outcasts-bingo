package com.clanbingo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.google.gson.Gson;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Before;
import org.junit.Test;

public class BingoLogicTest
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
	public void libraryHasAbout500UniqueTasksWithPictures()
	{
		assertTrue(library.all().size() >= 500);
		Set<String> ids = new HashSet<>();
		int withIcon = 0;
		for (BingoTask t : library.all())
		{
			assertTrue("duplicate " + t.getId(), ids.add(t.getId()));
			assertNotNull(t.getName(), t.getType());
			if (t.getIconItemId() != null || t.getSkillIcon() != null)
			{
				withIcon++;
			}
		}
		assertTrue(withIcon > 450);
		assertTrue(library.bosses().size() > 50);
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
	public void killCountCounts()
	{
		Board b = boardWith("kill-zulrah-x50");
		Map<String, Long> mine = new HashMap<>();
		for (int i = 0; i < 60; i++)
		{
			tracker.onChatMessage(b, mine, "Your Zulrah kill count is: " + i + ".");
		}
		assertEquals(50L, (long) mine.get("kill-zulrah-x50"));
	}

	@Test
	public void gauntletDoesNotCountCorrupted()
	{
		Board b = boardWith("complete-the-gauntlet-x5");
		Map<String, Long> mine = new HashMap<>();
		tracker.onChatMessage(b, mine, "Your Corrupted Gauntlet completion count is: 2.");
		assertFalse(mine.containsKey("complete-the-gauntlet-x5"));
		tracker.onChatMessage(b, mine, "Your Gauntlet completion count is: 2.");
		assertEquals(1L, (long) mine.get("complete-the-gauntlet-x5"));
	}

	@Test
	public void customTasks()
	{
		BossInfo vork = library.boss("Vorkath");
		assertNotNull(vork);
		String kc = TaskLibrary.customKcId(vork, 75);
		assertEquals("Kill Vorkath x75", library.get(kc).getName());
		assertNotNull(library.get(kc).getIconItemId());
		String drop = TaskLibrary.customDropId(library.boss("Zulrah"), 3);
		assertEquals("Get 3 Zulrah uniques", library.get(drop).getName());
		assertEquals("Gain 1.5M Fishing XP", library.get(TaskLibrary.customXpId("Fishing", 1_500_000)).getName());
		assertNull(library.get("custom|KC|Not a boss|5"));

		Board b = Board.create("t", 3);
		b.setTaskAt(0, kc);
		b.setTaskAt(1, drop);
		Map<String, Long> mine = new HashMap<>();
		tracker.onChatMessage(b, mine, "Your Vorkath kill count is: 9.");
		tracker.onItem(b, mine, "Tanzanite fang", 1);
		tracker.onItem(b, mine, "Magic fang", 1);
		assertEquals(1L, (long) mine.get(kc));
		assertEquals(2L, (long) mine.get(drop));
	}

	@Test
	public void teamsAddUpAndScore()
	{
		Board b = Board.create("t", 3);
		b.setTaskAt(0, "kill-zulrah-x50");
		b.setTaskAt(1, "get-tanzanite-fang");
		b.setTaskAt(2, "gain-100k-fishing-xp");
		LiveState s = new LiveState();
		s.setBoard(b);
		s.getTeams().put("a", new LiveState.Team("Wolves", "#4caf50"));
		s.getTeams().put("b", new LiveState.Team("Ravens", "#42a5f5"));
		s.getMembers().put("Josh", "a");
		s.getMembers().put("Zezima", "a");
		s.getMembers().put("Woox", "b");
		put(s, "Josh", "kill-zulrah-x50", 30);
		put(s, "Zezima", "kill-zulrah-x50", 25);
		put(s, "Woox", "kill-zulrah-x50", 49);
		put(s, "Josh", "get-tanzanite-fang", 1);

		List<Standings.TeamResult> before = Standings.compute(library, s);
		Standings.TeamResult wolves = Standings.find(before, "a");
		assertEquals(2, wolves.getDone());
		assertEquals("Josh", wolves.getSquares().get(0).topContributor());
		assertEquals(0, Standings.find(before, "b").getDone());

		LiveState.Mark m = new LiveState.Mark();
		m.setTaskId("gain-100k-fishing-xp");
		m.setBy("Josh");
		s.getMarks().computeIfAbsent("a", k -> new HashMap<>()).put(LiveState.key(m.getTaskId()), m);
		assertTrue(Standings.find(Standings.compute(library, s), "a").getSquares().get(2).isPending());

		m.setStatus(LiveState.Mark.APPROVED);
		List<Standings.TeamResult> after = Standings.compute(library, s);
		Standings.TeamResult w2 = Standings.find(after, "a");
		assertEquals(3, w2.getDone());
		assertEquals(1, w2.getLines());
		assertEquals(3 + 5, w2.getPoints());
		assertEquals(1, w2.getRank());
		List<String> news = Standings.announcements(before, after);
		assertEquals(2, news.size());
		assertTrue(news.get(0), news.get(0).contains("completed Gain 100k Fishing XP"));
		assertTrue(news.get(1).contains("BINGO"));
	}

	@Test
	public void boardCodesRoundTrip()
	{
		Board b = boardWith("get-tanzanite-fang");
		b.setPrizeTotal("100M");
		Board copy = BoardCodec.parseBoard(gson, library, BoardCodec.exportBoard(gson, b));
		assertEquals(5, copy.getSize());
		assertEquals("get-tanzanite-fang", copy.taskAt(0));
		assertNull(copy.taskAt(1));
		assertEquals("100M", copy.getPrizeTotal());

		String live = BoardCodec.exportLive("https://outcasts-default-rtdb.firebaseio.com", "Ab12Cd34");
		String[] p = BoardCodec.parseLive(live);
		assertEquals("Ab12Cd34", p[1]);
	}

	@Test(expected = IllegalArgumentException.class)
	public void badCodeIsRejected()
	{
		BoardCodec.parseBoard(gson, library, "hello");
	}

	@Test
	public void timeframe()
	{
		Board b = Board.create("t", 3);
		b.setStartMillis(1000);
		b.setEndMillis(2000);
		assertFalse(b.running(999));
		assertTrue(b.running(1500));
		assertFalse(b.running(2000));
		assertTrue(b.ended(2500));
	}

	private void put(LiveState s, String player, String task, long v)
	{
		s.getProgress().computeIfAbsent(player, k -> new HashMap<>()).put(LiveState.key(task), v);
	}

	private Board boardWith(String taskId)
	{
		assertNotNull("missing task " + taskId, library.get(taskId));
		Board b = Board.create("t", 5);
		b.setTaskAt(0, taskId);
		return b;
	}
}
