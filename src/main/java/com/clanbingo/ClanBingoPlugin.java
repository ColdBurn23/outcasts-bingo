package com.clanbingo;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.inject.Provides;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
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
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.loottracker.LootReceived;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.DrawManager;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;
import net.runelite.http.api.loottracker.LootRecordType;
import okhttp3.OkHttpClient;

@Slf4j
@PluginDescriptor(
	name = "OSRS Outcasts Bingo",
	description = "Clan bingo boards with 500+ tasks, teams, prizes and live progress",
	tags = {"bingo", "clan", "event", "competition", "tasks", "teams"}
)
public class ClanBingoPlugin extends Plugin
{
	private static final String SOLO_TEAM = "solo";
	private static final String SOLO_PLAYER = "you";
	private static final String[] TEAM_COLORS = {"#4caf50", "#42a5f5", "#ef6c00", "#ab47bc", "#ffca28", "#ec407a", "#26a69a", "#8d6e63"};
	private static final long SYNC_SECONDS = 3;
	private static final long ONE_HOUR = TimeUnit.HOURS.toMillis(1);

	@Inject
	private Client client;

	@Inject
	private ClanBingoConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ItemManager itemManager;

	@Inject
	private SkillIconManager skillIconManager;

	@Inject
	private ChatMessageManager chatMessageManager;

	@Inject
	private Notifier notifier;

	@Inject
	private DrawManager drawManager;

	@Inject
	private OkHttpClient okHttpClient;

	@Inject
	private Gson gson;

	private TaskLibrary library;
	private ProgressTracker tracker;
	private LiveClient liveClient;
	private ClanBingoPanel panel;
	/** The big resizable board window, when open. */
	private javax.swing.JFrame popoutFrame;
	private ClanBingoPanel popoutPanel;
	private NavigationButton navButton;
	private ScheduledExecutorService syncExecutor;

	/** Your logged-in name, or null. */
	private volatile String playerName;
	/** Last seen XP per skill, so we can count gains. Client thread only. */
	private final Map<Skill, Integer> lastXp = new EnumMap<>(Skill.class);

	// ---- Everything below is guarded by "this" ----

	/** Solo board, or the last copy of the live board. */
	private LiveState state;
	/** Live board id, or null when playing on your own. */
	private String liveId;
	/** Your own progress: task id to amount. */
	private Map<String, Long> mine = new HashMap<>();
	/** Your team on the live board. */
	private String myTeam;
	/** The team whose board the panel shows (null = yours). */
	private String shownTeam;
	private List<Standings.TeamResult> results = new ArrayList<>();
	private boolean announceNext;
	private final List<Op> ops = new ArrayList<>();
	/** Send all your progress next time (after joining or logging in). */
	private boolean progressDirty;
	/** Tasks whose progress changed since the last send. */
	private final Set<String> dirtyTasks = new LinkedHashSet<>();
	/** True while the sync thread is sending writes; remote updates wait so they don't undo them. */
	private boolean writing;
	/** A remote update that arrived while writing. */
	private LiveState waitingRemote;
	private LiveStream stream;
	private String status = "";
	private boolean statusError;
	private long lastTick;

	/** A write to the live board, run in order on the sync thread. */
	private interface Op
	{
		void run(String base, String id) throws IOException;
	}

	/** What gets saved in the RuneLite config. */
	private static class Save
	{
		LiveState solo;
		String liveId;
		String team;
		Map<String, Long> mine;
	}

	@Override
	protected void startUp() throws IOException
	{
		library = TaskLibrary.load(gson);
		tracker = new ProgressTracker(library);
		liveClient = new LiveClient(okHttpClient, gson);
		load();

		panel = new ClanBingoPanel(this, library, itemManager, skillIconManager, false);
		BufferedImage icon = ImageUtil.loadImageResource(getClass(), "icon.png");
		navButton = NavigationButton.builder()
			.tooltip("OSRS Outcasts Bingo")
			.icon(icon)
			.priority(8)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		refresh();

		syncExecutor = Executors.newSingleThreadScheduledExecutor();
		syncExecutor.scheduleWithFixedDelay(this::tick, 0, SYNC_SECONDS, TimeUnit.SECONDS);
	}

	@Override
	protected void shutDown()
	{
		if (syncExecutor != null)
		{
			syncExecutor.shutdownNow();
			syncExecutor = null;
		}
		synchronized (this)
		{
			stopStream();
		}
		clientToolbar.removeNavigation(navButton);
		navButton = null;
		ClanBingoPanel old = panel;
		SwingUtilities.invokeLater(old::dispose);
		panel = null;
		SwingUtilities.invokeLater(this::closePopout);
		lastXp.clear();
		playerName = null;
	}

	// =====================================================================
	// Game events (client thread)
	// =====================================================================

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		if (playerName == null)
		{
			Player p = client.getLocalPlayer();
			if (p != null && p.getName() != null)
			{
				playerName = Text.sanitize(p.getName());
				synchronized (this)
				{
					progressDirty = true;
				}
				refresh();
			}
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN)
		{
			lastXp.clear();
			playerName = null;
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		ChatMessageType type = event.getType();
		if (type != ChatMessageType.GAMEMESSAGE && type != ChatMessageType.SPAM)
		{
			return;
		}
		String message = Text.removeTags(event.getMessage());
		Set<String> changed;
		synchronized (this)
		{
			if (!counting())
			{
				return;
			}
			changed = tracker.onChatMessage(state.getBoard(), mine, message);
		}
		if (ProgressTracker.isPetMessage(message))
		{
			gotPet();
		}
		afterProgress(changed);
	}

	@Subscribe
	public void onNpcLootReceived(NpcLootReceived event)
	{
		onItems(event.getItems());
	}

	/** Raids, chests, clue caskets and other loot that isn't from an NPC (posted by the Loot Tracker plugin). */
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
		List<String> names = new ArrayList<>();
		List<Integer> qty = new ArrayList<>();
		for (ItemStack item : items)
		{
			names.add(itemManager.getItemComposition(item.getId()).getName());
			qty.add(item.getQuantity());
		}
		Set<String> changed = new LinkedHashSet<>();
		synchronized (this)
		{
			if (!counting())
			{
				return;
			}
			for (int i = 0; i < names.size(); i++)
			{
				changed.addAll(tracker.onItem(state.getBoard(), mine, names.get(i), qty.get(i)));
			}
		}
		afterProgress(changed);
	}

	@Subscribe
	public void onStatChanged(StatChanged event)
	{
		Skill skill = event.getSkill();
		int xp = event.getXp();
		Integer prev = lastXp.put(skill, xp);
		if (prev == null || xp <= prev)
		{
			return; // first value after login is the starting point, not a gain
		}
		long gained = xp - prev;
		Set<String> changed;
		synchronized (this)
		{
			if (!counting())
			{
				return;
			}
			changed = tracker.onXp(state.getBoard(), mine, skill.getName(), gained);
			changed.addAll(tracker.onXp(state.getBoard(), mine, "Overall", gained));
		}
		afterProgress(changed);
	}

	/** Should game events count right now? Caller holds the lock. */
	private boolean counting()
	{
		if (state == null || state.getBoard() == null || !state.getBoard().running(System.currentTimeMillis()))
		{
			return false;
		}
		return liveId == null || myTeam != null;
	}

	private void afterProgress(Set<String> changed)
	{
		if (changed.isEmpty())
		{
			return;
		}
		synchronized (this)
		{
			dirtyTasks.addAll(changed);
			List<Standings.TeamResult> before = results;
			recompute();
			Standings.TeamResult b = Standings.find(before, teamKey());
			Standings.TeamResult a = Standings.find(results, teamKey());
			if (a != null && b != null && b.getSquares().size() == a.getSquares().size())
			{
				for (Standings.Square s : a.getSquares())
				{
					if (s.isCompleted() && changed.contains(s.getTaskId()) && !b.getSquares().get(s.getIndex()).isCompleted()
						&& config.proofScreenshots())
					{
						takeProof(teamKey(), s.getTaskId());
					}
				}
			}
			announce(before, results);
			save();
		}
		refresh();
	}

	private void gotPet()
	{
		synchronized (this)
		{
			if (!state.getBoard().isPetWildcards())
			{
				return;
			}
			final String team = teamKey();
			LiveState.Wildcard w = new LiveState.Wildcard();
			w.setBy(me());
			w.setAt(System.currentTimeMillis());
			if (liveId == null)
			{
				state.getWildcards().computeIfAbsent(team, k -> new LinkedHashMap<>()).put("w" + w.getAt(), w);
				List<Standings.TeamResult> before = results;
				recompute();
				announce(before, results);
				save();
			}
			else
			{
				queue((base, id) -> liveClient.post(base, "boards/" + id + "/wildcards/" + team, w));
			}
		}
		refresh();
	}

	// =====================================================================
	// Sync (sync thread)
	// =====================================================================

	private void tick()
	{
		try
		{
			syncOnce();
			timeAnnouncements();
		}
		catch (Exception e)
		{
			log.warn("Bingo sync failed", e);
		}
	}

	/** Sends queued writes and your progress, and keeps the live stream connected. Sync thread. */
	private void syncOnce()
	{
		String base = LiveClient.cleanBaseUrl(config.serverUrl());
		String id;
		List<Op> todo;
		Map<String, Long> full = null;
		Map<String, Long> changes = null;
		String meKey = null;
		synchronized (this)
		{
			id = liveId;
			if (id == null || !config.liveSync() || base == null)
			{
				stopStream();
				if (id != null)
				{
					setStatus(!config.liveSync() ? "Live board sync is off. Turn it on in this plugin's settings."
						: "Set the Database URL in this plugin's settings.", true);
					refresh();
				}
				return;
			}
			if (stream == null || !stream.getBoardId().equals(id) || !stream.getBase().equals(base))
			{
				stopStream();
				final String sid = id;
				stream = new LiveStream(okHttpClient, gson, base, id, tree -> onRemote(sid, tree), err -> onStreamError(sid, err));
				stream.start();
			}
			todo = new ArrayList<>(ops);
			ops.clear();
			if (playerName != null && myTeam != null)
			{
				meKey = LiveState.key(playerName);
				if (progressDirty)
				{
					full = keyed(mine);
				}
				else if (!dirtyTasks.isEmpty())
				{
					changes = new LinkedHashMap<>();
					for (String t : dirtyTasks)
					{
						if (state.getBoard().contains(t))
						{
							changes.put(LiveState.key(t), mine.getOrDefault(t, 0L));
						}
					}
				}
				progressDirty = false;
				dirtyTasks.clear();
			}
			if (todo.isEmpty() && full == null && (changes == null || changes.isEmpty()))
			{
				return;
			}
			writing = true;
		}
		boolean ok = false;
		try
		{
			for (int i = 0; i < todo.size(); i++)
			{
				try
				{
					todo.get(i).run(base, id);
				}
				catch (IOException e)
				{
					synchronized (this)
					{
						ops.addAll(0, todo.subList(i, todo.size()));
					}
					throw e;
				}
			}
			if (full != null)
			{
				liveClient.put(base, "boards/" + id + "/progress/" + meKey, full);
			}
			else if (changes != null && !changes.isEmpty())
			{
				liveClient.patch(base, "boards/" + id + "/progress/" + meKey, changes);
			}
			ok = true;
		}
		catch (IOException e)
		{
			synchronized (this)
			{
				if (full != null || changes != null)
				{
					progressDirty = true;
				}
				setStatus("Can't reach the live board: " + e.getMessage() + ". Retrying.", true);
			}
			refresh();
		}
		finally
		{
			LiveState w;
			synchronized (this)
			{
				writing = false;
				w = waitingRemote;
				waitingRemote = null;
			}
			if (ok && w != null)
			{
				applyRemote(id, w);
			}
		}
	}

	/** Stream thread: the board changed on the server. */
	private void onRemote(String id, com.google.gson.JsonObject tree)
	{
		LiveState remote;
		try
		{
			remote = gson.fromJson(tree, LiveState.class);
		}
		catch (RuntimeException e)
		{
			log.debug("Bad live board data", e);
			return;
		}
		remote = remote == null ? new LiveState() : remote.normalize();
		synchronized (this)
		{
			if (writing || !ops.isEmpty())
			{
				waitingRemote = remote;
				ScheduledExecutorService ex = syncExecutor;
				if (ex != null)
				{
					ex.execute(this::tick);
				}
				return;
			}
		}
		applyRemote(id, remote);
	}

	private void onStreamError(String id, String error)
	{
		synchronized (this)
		{
			if (id.equals(liveId))
			{
				setStatus("Live board connection lost (" + error + "). Reconnecting…", true);
			}
		}
		refresh();
	}

	/** Puts a fresh copy of the live board in place, keeping your own progress. */
	private void applyRemote(String id, LiveState remote)
	{
		synchronized (this)
		{
			if (!id.equals(liveId))
			{
				return;
			}
			if (remote.getBoard() == null)
			{
				setStatus("Couldn't find this live board. Check the code, or ask the host to share it again.", true);
				refresh();
				return;
			}
			if (playerName != null)
			{
				String k = LiveState.key(playerName);
				mergeMine(remote.getBoard(), remote.getProgress().get(k));
				if (myTeam == null)
				{
					myTeam = remote.getMembers().get(k);
					if (myTeam != null)
					{
						progressDirty = true;
					}
				}
				if (myTeam != null && remote.getTeams().containsKey(myTeam))
				{
					remote.getMembers().put(k, myTeam);
				}
				else
				{
					myTeam = null;
				}
			}
			List<Standings.TeamResult> before = results;
			state = remote;
			recompute();
			if (announceNext)
			{
				announce(before, results);
			}
			announceNext = true;
			int players = remote.getMembers().size();
			setStatus("Live · " + remote.getTeams().size() + " team" + (remote.getTeams().size() == 1 ? "" : "s")
				+ " · " + players + " player" + (players == 1 ? "" : "s") + " · updated " + clock(), false);
			save();
		}
		refresh();
	}

	/** Caller holds the lock. */
	private void stopStream()
	{
		if (stream != null)
		{
			stream.stop();
			stream = null;
		}
	}

	/** Takes the larger of local and saved progress, so reinstalling doesn't lose anything. Caller holds the lock. */
	private void mergeMine(Board board, Map<String, Long> theirs)
	{
		if (theirs == null)
		{
			return;
		}
		for (String taskId : board.getTasks())
		{
			Long v = theirs.get(LiveState.key(taskId));
			if (v != null && v > mine.getOrDefault(taskId, 0L))
			{
				mine.put(taskId, v);
			}
		}
	}

	/** Your progress on this board's tasks, with database-safe keys. Caller holds the lock. */
	private Map<String, Long> keyed(Map<String, Long> progress)
	{
		Map<String, Long> out = new LinkedHashMap<>();
		for (Map.Entry<String, Long> e : progress.entrySet())
		{
			if (e.getValue() != null && e.getValue() > 0 && state.getBoard().contains(e.getKey()))
			{
				out.put(LiveState.key(e.getKey()), e.getValue());
			}
		}
		return out;
	}

	/** "Started", "1 hour left" and "over" lines. */
	private void timeAnnouncements()
	{
		long now = System.currentTimeMillis();
		List<String> lines = new ArrayList<>();
		synchronized (this)
		{
			Board b = state.getBoard();
			long prev = lastTick;
			lastTick = now;
			if (prev == 0 || b == null)
			{
				return;
			}
			if (b.getStartMillis() > 0 && prev < b.getStartMillis() && now >= b.getStartMillis())
			{
				lines.add(b.getName() + " has started! Good luck.");
			}
			long oneHourLeft = b.getEndMillis() - ONE_HOUR;
			if (b.getEndMillis() > 0 && prev < oneHourLeft && now >= oneHourLeft && now < b.getEndMillis())
			{
				lines.add("1 hour left in " + b.getName() + "!");
			}
			if (b.getEndMillis() > 0 && prev < b.getEndMillis() && now >= b.getEndMillis())
			{
				Standings.TeamResult best = null;
				for (Standings.TeamResult r : results)
				{
					if (r.getRank() == 1 && best == null)
					{
						best = r;
					}
				}
				String first = b.getPrizeSplit().isEmpty() ? "" : b.getPrizeSplit().get(0).trim();
				String prize = b.hasPrize() && !first.isEmpty() ? " and wins " + prizeText(b, first) : "";
				lines.add(b.getName() + " is over!"
					+ (best != null && results.size() > 1 ? " " + best.getName() + " takes 1st place" + prize + "." : ""));
			}
		}
		for (String l : lines)
		{
			clanLine(l);
		}
		refresh();
	}

	static String prizeText(Board b, String amount)
	{
		String a = amount.trim();
		if (b.isBond())
		{
			return a + (a.equals("1") ? " bond" : " bonds");
		}
		return a + " gold";
	}

	// =====================================================================
	// Proof screenshots
	// =====================================================================

	/** Screenshots the game on the next frame and uploads it as proof for a square. Caller holds the lock. */
	private void takeProof(String team, String taskId)
	{
		final String id = liveId;
		if (id == null || team == null)
		{
			return;
		}
		final String by = me();
		drawManager.requestNextFrameListener(image ->
		{
			ScheduledExecutorService ex = syncExecutor;
			if (ex == null)
			{
				return;
			}
			ex.execute(() ->
			{
				String jpg = encodeJpeg(image);
				if (jpg == null)
				{
					return;
				}
				JsonObject proof = new JsonObject();
				proof.addProperty("by", by);
				proof.addProperty("at", System.currentTimeMillis());
				proof.addProperty("jpg", jpg);
				synchronized (this)
				{
					if (id.equals(liveId))
					{
						ops.add((base, bid) -> liveClient.put(base, "proofs/" + bid + "/" + team + "/" + LiveState.key(taskId), proof));
					}
				}
			});
		});
	}

	/** Shrinks to at most 640 px wide and returns base64 JPEG, or null. */
	private static String encodeJpeg(Image image)
	{
		try
		{
			int w = image.getWidth(null);
			int h = image.getHeight(null);
			if (w <= 0 || h <= 0)
			{
				return null;
			}
			double scale = Math.min(1.0, 640.0 / w);
			int sw = (int) Math.round(w * scale);
			int sh = (int) Math.round(h * scale);
			BufferedImage rgb = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_RGB);
			Graphics2D g = rgb.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.drawImage(image, 0, 0, sw, sh, null);
			g.dispose();
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(rgb, "jpg", out);
			return Base64.getEncoder().encodeToString(out.toByteArray());
		}
		catch (IOException e)
		{
			log.debug("Couldn't encode proof screenshot", e);
			return null;
		}
	}

	/** Downloads a square's proof screenshot. Calls back on the Swing thread with the image, or null. */
	void fetchProof(String team, String taskId, Consumer<BufferedImage> callback)
	{
		String base = LiveClient.cleanBaseUrl(config.serverUrl());
		String id;
		synchronized (this)
		{
			id = liveId;
		}
		ScheduledExecutorService ex = syncExecutor;
		if (id == null || base == null || ex == null || !config.liveSync())
		{
			SwingUtilities.invokeLater(() -> callback.accept(null));
			return;
		}
		ex.execute(() ->
		{
			BufferedImage img = null;
			try
			{
				String json = liveClient.getJson(base, "proofs/" + id + "/" + team + "/" + LiveState.key(taskId));
				JsonObject o = json == null || json.equals("null") ? null : gson.fromJson(json, JsonObject.class);
				if (o != null && o.has("jpg"))
				{
					img = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(o.get("jpg").getAsString())));
				}
			}
			catch (IOException | RuntimeException e)
			{
				log.debug("Couldn't load proof", e);
			}
			BufferedImage result = img;
			SwingUtilities.invokeLater(() -> callback.accept(result));
		});
	}

	// =====================================================================
	// Actions from the panel (Swing thread)
	// =====================================================================

	synchronized BingoView view()
	{
		BingoView v = new BingoView();
		v.setBoard(gson.fromJson(gson.toJson(state.getBoard()), Board.class));
		v.setTeams(results);
		v.setMyTeam(liveId == null ? SOLO_TEAM : myTeam);
		v.setMe(playerName);
		v.setLive(liveId != null);
		v.setHost(isHost());
		v.setCanEdit(isHost());
		v.setStatus(status);
		v.setStatusError(statusError);
		v.setNow(System.currentTimeMillis());
		String shown = shownTeam != null ? shownTeam : teamKey();
		Standings.TeamResult s = shown == null ? null : Standings.find(results, shown);
		if (s == null && !results.isEmpty())
		{
			s = results.get(0);
		}
		v.setShown(s);
		v.setWildcardsLeft(teamKey() == null ? 0 : state.wildcardsLeft(teamKey()));
		for (Standings.TeamResult r : results)
		{
			for (Standings.Square sq : r.getSquares())
			{
				if (sq.isPending())
				{
					BingoView.Pending p = new BingoView.Pending();
					p.setTeamKey(r.getKey());
					p.setTeamName(r.getName());
					p.setSquare(sq);
					v.getPending().add(p);
				}
			}
		}
		return v;
	}

	synchronized boolean isHost()
	{
		return liveId == null || state.isHost(playerName);
	}

	synchronized void showTeam(String teamKey)
	{
		shownTeam = teamKey;
		refresh();
	}

	synchronized void setTask(int index, String taskId)
	{
		if (!isHost() || (taskId != null && state.getBoard().contains(taskId)))
		{
			return;
		}
		state.getBoard().setTaskAt(index, taskId);
		boardChanged();
	}

	synchronized void newBoard(String name, int size)
	{
		if (!isHost())
		{
			return;
		}
		Board old = state.getBoard();
		Board b = Board.create(name, size);
		b.setPrizeKind(old.getPrizeKind());
		b.setPetWildcards(old.isPetWildcards());
		state.setBoard(b);
		mine.clear();
		progressDirty = true;
		if (liveId == null)
		{
			state.getMarks().clear();
			state.getWildcards().clear();
		}
		boardChanged();
	}

	synchronized void updateSettings(Board settings)
	{
		if (!isHost())
		{
			return;
		}
		Board b = state.getBoard();
		b.setName(settings.getName());
		b.setPrizeKind(settings.getPrizeKind());
		b.setPrizeTotal(settings.getPrizeTotal());
		b.setPrizeSplit(settings.getPrizeSplit());
		b.setStartMillis(settings.getStartMillis());
		b.setEndMillis(settings.getEndMillis());
		b.setPetWildcards(settings.isPetWildcards());
		if (settings.getSize() != b.getSize())
		{
			b.resize(settings.getSize());
		}
		boardChanged();
	}

	synchronized void fillRandom(String category)
	{
		if (!isHost())
		{
			return;
		}
		Board b = state.getBoard();
		List<BingoTask> pool = library.search("", category);
		pool.removeIf(t -> b.contains(t.getId()));
		Random rng = new Random();
		for (int i = 0; i < b.getTasks().size(); i++)
		{
			if (b.taskAt(i) == null && !pool.isEmpty())
			{
				b.setTaskAt(i, pool.remove(rng.nextInt(pool.size())).getId());
			}
		}
		boardChanged();
	}

	/** Saves a board change and, on a live board, sends it to everyone. Caller holds the lock. */
	private void boardChanged()
	{
		if (liveId != null)
		{
			final Board copy = gson.fromJson(gson.toJson(state.getBoard()), Board.class);
			queue((base, id) -> liveClient.put(base, "boards/" + id + "/board", copy));
		}
		recompute();
		save();
		refresh();
	}

	/**
	 * Ticks a square off by hand (or with a pet wildcard). The host's own ticks count straight away;
	 * everyone else's wait for the host to approve. Returns an error message, or null.
	 */
	synchronized String markDone(int index, boolean wildcard)
	{
		String taskId = state.getBoard().taskAt(index);
		long now = System.currentTimeMillis();
		if (taskId == null)
		{
			return "That square is empty.";
		}
		if (liveId != null && myTeam == null)
		{
			return "Join a team first (Teams & scores).";
		}
		if (!state.getBoard().started(now))
		{
			return "The bingo hasn't started yet.";
		}
		if (state.getBoard().ended(now))
		{
			return "The bingo is over, so the board is frozen.";
		}
		String team = teamKey();
		String wildcardId = null;
		if (wildcard)
		{
			Map<String, LiveState.Wildcard> w = state.getWildcards().get(team);
			if (w != null)
			{
				for (Map.Entry<String, LiveState.Wildcard> e : w.entrySet())
				{
					if (e.getValue() != null && e.getValue().getUsedOn() == null)
					{
						wildcardId = e.getKey();
						break;
					}
				}
			}
			if (wildcardId == null)
			{
				return "Your team has no pet wildcards left.";
			}
		}
		LiveState.Mark m = new LiveState.Mark();
		m.setTaskId(taskId);
		m.setBy(me());
		m.setAt(now);
		m.setWildcard(wildcard);
		m.setStatus(isHost() ? LiveState.Mark.APPROVED : LiveState.Mark.PENDING);
		String tk = LiveState.key(taskId);
		final String wid = wildcardId;
		List<Standings.TeamResult> before = results;
		state.getMarks().computeIfAbsent(team, k -> new LinkedHashMap<>()).put(tk, m);
		if (wid != null)
		{
			state.getWildcards().get(team).get(wid).setUsedOn(taskId);
		}
		if (liveId != null)
		{
			queue((base, id) -> liveClient.put(base, "boards/" + id + "/marks/" + team + "/" + tk, m));
			if (wid != null)
			{
				queue((base, id) -> liveClient.put(base, "boards/" + id + "/wildcards/" + team + "/" + wid + "/usedOn", taskId));
			}
			if (config.proofScreenshots())
			{
				takeProof(team, taskId);
			}
		}
		recompute();
		announce(before, results);
		save();
		refresh();
		return null;
	}

	/** Host: approve or reject a square someone ticked by hand. */
	synchronized void review(String team, String taskId, boolean approve)
	{
		if (!isHost())
		{
			return;
		}
		String tk = LiveState.key(taskId);
		Map<String, LiveState.Mark> marks = state.getMarks().get(team);
		LiveState.Mark m = marks == null ? null : marks.get(tk);
		if (m == null)
		{
			return;
		}
		List<Standings.TeamResult> before = results;
		if (approve)
		{
			m.setStatus(LiveState.Mark.APPROVED);
			if (liveId != null)
			{
				queue((base, id) -> liveClient.put(base, "boards/" + id + "/marks/" + team + "/" + tk + "/status", LiveState.Mark.APPROVED));
			}
		}
		else
		{
			marks.remove(tk);
			String freed = null;
			Map<String, LiveState.Wildcard> wc = state.getWildcards().get(team);
			if (m.isWildcard() && wc != null)
			{
				for (Map.Entry<String, LiveState.Wildcard> e : wc.entrySet())
				{
					if (e.getValue() != null && taskId.equals(e.getValue().getUsedOn()))
					{
						e.getValue().setUsedOn(null);
						freed = e.getKey();
						break;
					}
				}
			}
			final String wid = freed;
			if (liveId != null)
			{
				queue((base, id) -> liveClient.delete(base, "boards/" + id + "/marks/" + team + "/" + tk));
				if (wid != null)
				{
					queue((base, id) -> liveClient.delete(base, "boards/" + id + "/wildcards/" + team + "/" + wid + "/usedOn"));
				}
			}
		}
		recompute();
		announce(before, results);
		save();
		refresh();
	}

	/** Clears your own progress on every square (and, solo, the hand-ticked squares). */
	synchronized void resetMyProgress()
	{
		mine.clear();
		progressDirty = true;
		if (liveId == null)
		{
			state.getMarks().clear();
			state.getWildcards().clear();
		}
		recompute();
		save();
		refresh();
	}

	/** Starts a live board from the current board, with you as host. Returns an error message, or null. */
	synchronized String goLive()
	{
		if (!config.liveSync())
		{
			return "Turn on \"Live board sync\" in this plugin's settings first.";
		}
		if (LiveClient.cleanBaseUrl(config.serverUrl()) == null)
		{
			return "Put your clan's Firebase database address in \"Database URL\" in this plugin's settings first.";
		}
		if (playerName == null)
		{
			return "Log in to the game first, so the board knows who the host is.";
		}
		LiveState s = new LiveState();
		s.setBoard(gson.fromJson(gson.toJson(state.getBoard()), Board.class));
		s.setHost(playerName);
		String team = "t1";
		s.getTeams().put(team, new LiveState.Team("Team 1", TEAM_COLORS[0]));
		s.getMembers().put(LiveState.key(playerName), team);
		stopStream();
		liveId = newId();
		myTeam = team;
		shownTeam = null;
		mine.clear();
		state = s;
		announceNext = false;
		ops.clear();
		final LiveState first = gson.fromJson(gson.toJson(s), LiveState.class);
		queue((base, id) -> liveClient.put(base, "boards/" + id, first));
		setStatus("Starting live board…", false);
		recompute();
		save();
		refresh();
		return null;
	}

	synchronized void leaveLive()
	{
		stopStream();
		LiveState solo = soloState(gson.fromJson(gson.toJson(state.getBoard()), Board.class));
		liveId = null;
		myTeam = null;
		shownTeam = null;
		ops.clear();
		mine.clear();
		state = solo;
		setStatus("", false);
		recompute();
		save();
		refresh();
	}

	synchronized void joinTeam(String team)
	{
		if (liveId == null || playerName == null || !state.getTeams().containsKey(team))
		{
			return;
		}
		myTeam = team;
		shownTeam = null;
		String k = LiveState.key(playerName);
		state.getMembers().put(k, team);
		queue((base, id) -> liveClient.put(base, "boards/" + id + "/members/" + k, team));
		progressDirty = true;
		recompute();
		save();
		refresh();
	}

	synchronized void addTeam(String name)
	{
		if (liveId == null || !isHost())
		{
			return;
		}
		int n = state.getTeams().size();
		String key = "t" + (n + 1);
		while (state.getTeams().containsKey(key))
		{
			key = key + "x";
		}
		LiveState.Team t = new LiveState.Team(name, TEAM_COLORS[n % TEAM_COLORS.length]);
		state.getTeams().put(key, t);
		final String k = key;
		queue((base, id) -> liveClient.put(base, "boards/" + id + "/teams/" + k, t));
		recompute();
		refresh();
	}

	synchronized String shareCode()
	{
		if (liveId != null)
		{
			return BoardCodec.exportLive(LiveClient.cleanBaseUrl(config.serverUrl()), liveId);
		}
		return BoardCodec.exportBoard(gson, state.getBoard());
	}

	/** Loads a board code or joins a live board. Returns an error message, or null. */
	String importCode(String code)
	{
		if (BoardCodec.isLiveCode(code))
		{
			String[] p;
			try
			{
				p = BoardCodec.parseLive(code);
			}
			catch (IllegalArgumentException e)
			{
				return e.getMessage();
			}
			if (!config.liveSync())
			{
				return "This is a live board. Turn on \"Live board sync\" in this plugin's settings, then import it again.";
			}
			configManager.setConfiguration(ClanBingoConfig.GROUP, ClanBingoConfig.SERVER_KEY, p[0]);
			synchronized (this)
			{
				stopStream();
				liveId = p[1];
				myTeam = null;
				shownTeam = null;
				mine.clear();
				ops.clear();
				announceNext = false;
				state = soloState(gson.fromJson(gson.toJson(state.getBoard()), Board.class));
				state.getTeams().clear();
				state.getMembers().clear();
				results = new ArrayList<>();
				setStatus("Joining live board…", false);
				save();
			}
			ScheduledExecutorService ex = syncExecutor;
			if (ex != null)
			{
				ex.execute(this::tick);
			}
			refresh();
			return null;
		}
		Board b;
		try
		{
			b = BoardCodec.parseBoard(gson, library, code);
		}
		catch (IllegalArgumentException e)
		{
			return e.getMessage();
		}
		synchronized (this)
		{
			stopStream();
			liveId = null;
			myTeam = null;
			mine.clear();
			state = soloState(b);
			recompute();
			save();
		}
		refresh();
		return null;
	}

	// =====================================================================
	// Helpers
	// =====================================================================

	/** Your team key ("solo" when not live, null if you haven't joined a team). Caller holds the lock. */
	private String teamKey()
	{
		return liveId == null ? SOLO_TEAM : myTeam;
	}

	private String me()
	{
		String n = playerName;
		return n != null ? n : "You";
	}

	private LiveState soloState(Board board)
	{
		LiveState s = new LiveState();
		s.setBoard(board);
		s.getTeams().put(SOLO_TEAM, new LiveState.Team("You", TEAM_COLORS[0]));
		s.getMembers().put(SOLO_PLAYER, SOLO_TEAM);
		return s;
	}

	/** Recomputes the standings from the board state plus your own progress. Caller holds the lock. */
	private void recompute()
	{
		if (liveId == null)
		{
			state.getProgress().put(SOLO_PLAYER, keyed(mine));
		}
		else if (playerName != null && myTeam != null)
		{
			state.getProgress().put(LiveState.key(playerName), keyed(mine));
		}
		results = Standings.compute(library, state);
	}

	/** Clan chat lines and a notification for what changed. Caller holds the lock. */
	private void announce(List<Standings.TeamResult> before, List<Standings.TeamResult> after)
	{
		for (String l : Standings.announcements(before, after))
		{
			clanLine(liveId == null ? l.replace("you (You)", "You").replace("You (You)", "You") : l);
		}
		String team = teamKey();
		Standings.TeamResult a = team == null ? null : Standings.find(after, team);
		Standings.TeamResult b = team == null || before == null ? null : Standings.find(before, team);
		if (config.notifyOnComplete() && a != null && b != null && a.getDone() > b.getDone())
		{
			notifier.notify("Bingo square complete! Your team has " + a.getDone() + " done.");
		}
	}

	private void clanLine(String text)
	{
		if (!config.clanChat())
		{
			return;
		}
		chatMessageManager.queue(QueuedMessage.builder()
			.type(ChatMessageType.CLAN_MESSAGE)
			.runeLiteFormattedMessage(new ChatMessageBuilder()
				.append(ChatColorType.HIGHLIGHT)
				.append("[Bingo] ")
				.append(ChatColorType.NORMAL)
				.append(text)
				.build())
			.build());
	}

	/** Adds a database write and wakes the sync thread. */
	private void queue(Op op)
	{
		synchronized (this)
		{
			ops.add(op);
		}
		ScheduledExecutorService ex = syncExecutor;
		if (ex != null)
		{
			ex.execute(this::tick);
		}
	}

	private void setStatus(String s, boolean error)
	{
		status = s;
		statusError = error;
	}

	private static String clock()
	{
		return java.time.LocalTime.now().withNano(0).toString();
	}

	private static String newId()
	{
		String chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
		SecureRandom r = new SecureRandom();
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < 12; i++)
		{
			sb.append(chars.charAt(r.nextInt(chars.length())));
		}
		return sb.toString();
	}

	/** Opens the board in its own big window you can resize and move (Swing thread). */
	void openPopout()
	{
		if (popoutFrame != null)
		{
			popoutFrame.toFront();
			return;
		}
		popoutPanel = new ClanBingoPanel(this, library, itemManager, skillIconManager, true);
		popoutFrame = new javax.swing.JFrame("OSRS Outcasts Bingo");
		popoutFrame.setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
		popoutFrame.setIconImage(ImageUtil.loadImageResource(getClass(), "icon.png"));
		popoutFrame.add(popoutPanel);
		popoutFrame.addWindowListener(new java.awt.event.WindowAdapter()
		{
			@Override
			public void windowClosed(java.awt.event.WindowEvent e)
			{
				if (popoutPanel != null)
				{
					popoutPanel.dispose();
				}
				popoutFrame = null;
				popoutPanel = null;
			}
		});
		popoutPanel.render(view());
		popoutFrame.pack();
		popoutFrame.setLocationRelativeTo(panel);
		popoutFrame.setVisible(true);
	}

	private void closePopout()
	{
		if (popoutFrame != null)
		{
			if (popoutPanel != null)
			{
				popoutPanel.dispose();
			}
			popoutFrame.dispose();
			popoutFrame = null;
			popoutPanel = null;
		}
	}

	/** Redraws the panels (any thread). */
	void refreshPanels()
	{
		refresh();
	}

	private void refresh()
	{
		SwingUtilities.invokeLater(() ->
		{
			if (popoutPanel != null)
			{
				popoutPanel.render(view());
			}
			if (panel != null)
			{
				panel.render(view());
			}
		});
	}

	// ---- Saving ----

	private synchronized void load()
	{
		String json = configManager.getConfiguration(ClanBingoConfig.GROUP, ClanBingoConfig.SAVE_KEY);
		Save s = null;
		if (json != null)
		{
			try
			{
				s = gson.fromJson(json, Save.class);
			}
			catch (RuntimeException e)
			{
				log.warn("Couldn't read saved bingo board, starting a new one", e);
			}
		}
		if (s != null && s.solo != null && s.solo.getBoard() != null)
		{
			state = s.solo.normalize();
			liveId = s.liveId;
			myTeam = s.team;
			mine = s.mine != null ? s.mine : new HashMap<>();
		}
		else
		{
			state = soloState(Board.create("OSRS Outcasts Bingo", 5));
		}
		if (liveId != null)
		{
			// Teams and everyone's progress come back from the database on the first sync.
			state.getTeams().clear();
			state.getMembers().clear();
			setStatus("Connecting to live board…", false);
		}
		recompute();
	}

	/** Caller holds the lock. */
	private void save()
	{
		Save s = new Save();
		s.liveId = liveId;
		s.team = myTeam;
		s.mine = mine;
		s.solo = liveId == null ? state : soloState(state.getBoard());
		configManager.setConfiguration(ClanBingoConfig.GROUP, ClanBingoConfig.SAVE_KEY, gson.toJson(s));
	}

	@Provides
	ClanBingoConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ClanBingoConfig.class);
	}
}
