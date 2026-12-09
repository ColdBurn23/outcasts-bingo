package com.clanbingo;

import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.GameState;
import net.runelite.api.Skill;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.StatChanged;
import net.runelite.client.Notifier;
import net.runelite.client.chat.ChatColorType;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.NpcLootReceived;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemStack;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.loottracker.LootReceived;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;
import net.runelite.http.api.loottracker.LootRecordType;

@Slf4j
@PluginDescriptor(
	name = "Clan Bingo",
	description = "Build a bingo board from 500+ tasks and track progress automatically",
	tags = {"bingo", "clan", "event", "competition", "tasks"}
)
public class ClanBingoPlugin extends Plugin
{
	@Inject
	private ClanBingoConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ItemManager itemManager;

	@Inject
	private ChatMessageManager chatMessageManager;

	@Inject
	private Notifier notifier;

	@Inject
	private Gson gson;

	private TaskLibrary library;
	private ProgressTracker tracker;
	private ClanBingoPanel panel;
	private NavigationButton navButton;

	/** Guarded by this. Read and changed from both the client thread and the Swing thread. */
	private Board board;

	/** Last seen XP per skill, so we can count gains. Client thread only. */
	private final Map<Skill, Integer> lastXp = new EnumMap<>(Skill.class);

	@Override
	protected void startUp() throws IOException
	{
		library = TaskLibrary.load(gson);
		tracker = new ProgressTracker(library);
		synchronized (this)
		{
			board = loadBoard();
		}

		panel = new ClanBingoPanel(this, library);
		BufferedImage icon = ImageUtil.loadImageResource(getClass(), "icon.png");
		navButton = NavigationButton.builder()
			.tooltip("Clan Bingo")
			.icon(icon)
			.priority(8)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		refreshPanel();
	}

	@Override
	protected void shutDown()
	{
		clientToolbar.removeNavigation(navButton);
		navButton = null;
		panel = null;
		lastXp.clear();
	}

	// ---------- Game events (client thread) ----------

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		ChatMessageType type = event.getType();
		if (type != ChatMessageType.GAMEMESSAGE && type != ChatMessageType.SPAM)
		{
			return;
		}
		String message = Text.removeTags(event.getMessage());
		List<Tile> done;
		boolean changed;
		synchronized (this)
		{
			long before = progressSum();
			done = tracker.onChatMessage(board, message);
			changed = progressSum() != before;
		}
		afterProgress(done, changed);
	}

	@Subscribe
	public void onNpcLootReceived(NpcLootReceived event)
	{
		onItems(event.getItems());
	}

	/** Raids, chests, clue caskets and other non-NPC loot (posted by the Loot Tracker plugin). */
	@Subscribe
	public void onLootReceived(LootReceived event)
	{
		if (event.getType() == LootRecordType.NPC || event.getType() == LootRecordType.PLAYER)
		{
			return; // NPC drops already arrive through NpcLootReceived
		}
		onItems(event.getItems());
	}

	private void onItems(Collection<ItemStack> items)
	{
		List<Tile> done = new ArrayList<>();
		boolean changed = false;
		for (ItemStack item : items)
		{
			String name = itemManager.getItemComposition(item.getId()).getName();
			synchronized (this)
			{
				long before = progressSum();
				done.addAll(tracker.onItem(board, name, item.getQuantity()));
				changed |= progressSum() != before;
			}
		}
		afterProgress(done, changed);
	}

	@Subscribe
	public void onStatChanged(StatChanged event)
	{
		Skill skill = event.getSkill();
		int xp = event.getXp();
		Integer prev = lastXp.put(skill, xp);
		if (prev == null || xp <= prev)
		{
			return; // first value after login is the baseline, not a gain
		}
		long gained = xp - prev;
		List<Tile> done = new ArrayList<>();
		boolean changed;
		synchronized (this)
		{
			long before = progressSum();
			done.addAll(tracker.onXp(board, skill.getName(), gained));
			done.addAll(tracker.onXp(board, "Overall", gained));
			changed = progressSum() != before;
		}
		afterProgress(done, changed);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN)
		{
			lastXp.clear(); // may log into a different account next
		}
	}

	private long progressSum()
	{
		long sum = 0;
		for (Tile t : board.getTiles())
		{
			sum += t.getProgress();
		}
		return sum;
	}

	private void afterProgress(List<Tile> done, boolean changed)
	{
		if (!changed && done.isEmpty())
		{
			return;
		}
		saveBoard();
		refreshPanel();
		for (Tile tile : done)
		{
			BingoTask task = library.get(tile.getTaskId());
			String name = task != null ? task.getName() : "a tile";
			if (config.announce())
			{
				chatMessageManager.queue(QueuedMessage.builder()
					.type(ChatMessageType.CONSOLE)
					.runeLiteFormattedMessage(new ChatMessageBuilder()
						.append(ChatColorType.HIGHLIGHT)
						.append("Bingo tile complete: ")
						.append(ChatColorType.NORMAL)
						.append(name)
						.build())
					.build());
			}
			if (config.notifyOnComplete())
			{
				notifier.notify("Bingo tile complete: " + name);
			}
		}
	}

	// ---------- Board actions (called from the panel on the Swing thread) ----------

	synchronized Board snapshot()
	{
		return gson.fromJson(gson.toJson(board), Board.class);
	}

	synchronized void setTask(int index, String taskId)
	{
		Tile tile = board.getTiles().get(index);
		tile.clear();
		tile.setTaskId(taskId);
		changedByUser();
	}

	synchronized void clearTile(int index)
	{
		board.getTiles().get(index).clear();
		changedByUser();
	}

	synchronized void toggleComplete(int index)
	{
		Tile tile = board.getTiles().get(index);
		BingoTask task = library.get(tile.getTaskId());
		if (task == null)
		{
			return;
		}
		boolean now = !tile.isCompleted();
		tile.setCompleted(now);
		tile.setProgress(now ? task.getAmount() : 0);
		tile.setCompletedAt(now ? System.currentTimeMillis() : 0);
		changedByUser();
	}

	synchronized void newBoard(String name, int size)
	{
		board = Board.create(name, size);
		changedByUser();
	}

	synchronized void renameBoard(String name)
	{
		board.setName(name);
		changedByUser();
	}

	synchronized void resetProgress()
	{
		for (Tile t : board.getTiles())
		{
			String id = t.getTaskId();
			t.clear();
			t.setTaskId(id);
		}
		changedByUser();
	}

	/** Puts random tasks (from the category, or any if null) on every empty tile. */
	synchronized void fillRandom(String category)
	{
		List<BingoTask> pool = library.search("", category);
		List<String> used = new ArrayList<>();
		for (Tile t : board.getTiles())
		{
			used.add(t.getTaskId());
		}
		pool.removeIf(t -> used.contains(t.getId()));
		Random rng = new Random();
		for (Tile t : board.getTiles())
		{
			if (t.getTaskId() == null && !pool.isEmpty())
			{
				t.setTaskId(pool.remove(rng.nextInt(pool.size())).getId());
			}
		}
		changedByUser();
	}

	synchronized String exportCode()
	{
		return BoardCodec.export(gson, board);
	}

	/** Replaces the board with the layout in the code. Throws IllegalArgumentException if the code is bad. */
	synchronized void importCode(String code)
	{
		board = BoardCodec.parse(gson, library, code);
		changedByUser();
	}

	private void changedByUser()
	{
		saveBoard();
		refreshPanel();
	}

	// ---------- Saving ----------

	private Board loadBoard()
	{
		String json = configManager.getConfiguration(ClanBingoConfig.GROUP, ClanBingoConfig.BOARD_KEY);
		if (json != null)
		{
			try
			{
				Board b = gson.fromJson(json, Board.class);
				if (b != null)
				{
					b.normalize();
					return b;
				}
			}
			catch (RuntimeException e)
			{
				log.warn("Couldn't read saved bingo board, starting a new one", e);
			}
		}
		return Board.create("Clan Bingo", 5);
	}

	private void saveBoard()
	{
		String json;
		synchronized (this)
		{
			json = gson.toJson(board);
		}
		configManager.setConfiguration(ClanBingoConfig.GROUP, ClanBingoConfig.BOARD_KEY, json);
	}

	private void refreshPanel()
	{
		SwingUtilities.invokeLater(() ->
		{
			if (panel != null)
			{
				panel.render(snapshot());
			}
		});
	}

	@Provides
	ClanBingoConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ClanBingoConfig.class);
	}
}
