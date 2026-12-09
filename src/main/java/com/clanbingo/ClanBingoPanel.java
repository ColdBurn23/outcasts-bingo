package com.clanbingo;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JProgressBar;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.api.Skill;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.IconTextField;
import net.runelite.client.util.AsyncBufferedImage;

/** The sidebar: board, task picker and teams. Swing thread only. */
class ClanBingoPanel extends PluginPanel
{
	private static final String BOARD_VIEW = "board";
	private static final String PICKER_VIEW = "picker";
	private static final String TEAMS_VIEW = "teams";
	private static final String ALL = "All categories";
	static final int POPOUT_WIDTH = 560;
	private static final Color GOLD = new Color(255, 213, 79);
	private static final Color ORANGE = new Color(255, 152, 31);
	private static final Color DONE = new Color(46, 125, 50);
	private static final Color DONE_EDGE = new Color(76, 175, 80);
	private static final Color STARTED = new Color(122, 90, 20);
	private static final Color STARTED_EDGE = new Color(197, 138, 30);
	private static final Color PENDING = new Color(40, 70, 110);
	private static final Color EMPTY = new Color(38, 38, 38);
	private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);
	private static final DateTimeFormatter SHOW = DateTimeFormatter.ofPattern("EEE MMM d, h:mm a", Locale.ENGLISH);
	private static final NumberFormat NUM = NumberFormat.getIntegerInstance();

	private final ClanBingoPlugin plugin;
	private final TaskLibrary library;
	private final ItemManager itemManager;
	private final SkillIconManager skillIconManager;
	private final Map<String, Image> imageCache = new HashMap<>();

	private final CardLayout cards = new CardLayout();
	private final JPanel root = new JPanel(cards);
	private final JPanel boardContent = new JPanel();
	private final JPanel teamsContent = new JPanel();
	private final JLabel clockLabel = new JLabel();
	/** Ticks the countdown once a second. */
	private final javax.swing.Timer clock = new javax.swing.Timer(1000, e -> tickClock(System.currentTimeMillis()));
	/** Which part of the timeframe the board was last drawn in (before / during / after). */
	private int drawnPhase = -1;
	private final JLabel statusLabel = new JLabel();

	// Picker
	private final JLabel pickerTitle = new JLabel();
	private final IconTextField search = new IconTextField();
	private final JComboBox<String> category = new JComboBox<>();
	private final DefaultListModel<BingoTask> results = new DefaultListModel<>();
	private final JList<BingoTask> resultList = new JList<>(results);
	private final JComboBox<String> customKind = new JComboBox<>(new String[]{"Boss kills", "Unique drops", "Skill XP"});
	private final JComboBox<BossInfo> customBoss = new JComboBox<>();
	private final JComboBox<String> customSkill = new JComboBox<>(TaskLibrary.SKILLS);
	private final JSpinner customAmount = new JSpinner(new SpinnerNumberModel(50, 1, 200_000_000, 1));
	private final JPanel customPresets = new JPanel(new GridLayout(0, 3, 3, 3));
	private final JLabel customPreview = new JLabel();
	private int pickingIndex = -1;

	private BingoView view;
	private String lastSignature;
	private boolean wildcardMode;
	/** true for the big pop-out window, false for the sidebar. */
	private final boolean popout;
	/** Width the board content is laid out to. */
	private final int contentWidth;
	/** Width text wraps at inside the content. */
	private final int textWidth;

	ClanBingoPanel(ClanBingoPlugin plugin, TaskLibrary library, ItemManager itemManager, SkillIconManager skillIconManager,
		boolean popout)
	{
		super(false);
		this.popout = popout;
		this.contentWidth = popout ? POPOUT_WIDTH : PANEL_WIDTH - 10;
		this.textWidth = contentWidth - 34;
		this.plugin = plugin;
		this.library = library;
		this.itemManager = itemManager;
		this.skillIconManager = skillIconManager;
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		boardContent.setLayout(new BoxLayout(boardContent, BoxLayout.Y_AXIS));
		boardContent.setBorder(new EmptyBorder(8, 8, 8, 8));
		teamsContent.setLayout(new BoxLayout(teamsContent, BoxLayout.Y_AXIS));
		teamsContent.setBorder(new EmptyBorder(8, 8, 8, 8));
		root.add(scroll(boardContent), BOARD_VIEW);
		root.add(buildPicker(), PICKER_VIEW);
		root.add(scroll(teamsContent), TEAMS_VIEW);
		add(root, BorderLayout.CENTER);
		clock.start();
	}

	/** Stops the countdown timer; call when the panel goes away. */
	void dispose()
	{
		clock.stop();
	}

	private static JScrollPane scroll(JPanel content)
	{
		JPanel wrap = new WidthTrackingPanel();
		wrap.add(content, BorderLayout.NORTH);
		JScrollPane sp = new JScrollPane(wrap);
		sp.setBorder(null);
		sp.getVerticalScrollBar().setUnitIncrement(16);
		sp.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
		return sp;
	}

	/** Always as wide as the scroll area, so nothing spills off the right edge. */
	private static final class WidthTrackingPanel extends JPanel implements javax.swing.Scrollable
	{
		WidthTrackingPanel()
		{
			super(new BorderLayout());
		}

		@Override
		public Dimension getPreferredScrollableViewportSize()
		{
			return getPreferredSize();
		}

		@Override
		public int getScrollableUnitIncrement(java.awt.Rectangle visible, int orientation, int direction)
		{
			return 16;
		}

		@Override
		public int getScrollableBlockIncrement(java.awt.Rectangle visible, int orientation, int direction)
		{
			return Math.max(16, visible.height - 32);
		}

		@Override
		public boolean getScrollableTracksViewportWidth()
		{
			return true;
		}

		@Override
		public boolean getScrollableTracksViewportHeight()
		{
			return false;
		}
	}

	@Override
	public Dimension getPreferredSize()
	{
		return popout ? new Dimension(POPOUT_WIDTH + 30, 800) : super.getPreferredSize();
	}

	// =====================================================================
	// Rendering
	// =====================================================================

	void render(BingoView v)
	{
		this.view = v;
		statusLabel.setText(v.getStatus() == null || v.getStatus().isEmpty() ? "" : wrap(esc(v.getStatus()), textWidth));
		statusLabel.setForeground(v.isStatusError() ? new Color(255, 120, 100) : new Color(140, 210, 140));
		tickClock(v.getNow());
		drawnPhase = phase(v.getBoard(), v.getNow());
		String sig = signature(v) + '|' + drawnPhase;
		if (sig.equals(lastSignature))
		{
			return; // nothing on the board changed; don't rebuild (it would close open menus)
		}
		lastSignature = sig;
		renderBoard(v);
		renderTeams(v);
		revalidate();
		repaint();
	}

	private static String signature(BingoView v)
	{
		StringBuilder sb = new StringBuilder();
		sb.append(v.getBoard()).append('|').append(v.getMyTeam()).append('|').append(v.isHost()).append('|')
			.append(v.isLive()).append('|').append(v.getWildcardsLeft()).append('|').append(v.getMe()).append('|')
			.append(v.getShown() == null ? "" : v.getShown().getKey()).append('|').append(v.getPending().size());
		for (Standings.TeamResult t : v.getTeams())
		{
			sb.append('|').append(t.getKey()).append(t.getName()).append(t.getPoints()).append(t.getMembers())
				.append(t.getWildcardsLeft());
			for (Standings.Square s : t.getSquares())
			{
				sb.append(',').append(s.getProgress()).append(s.isCompleted()).append(s.isPending()).append(s.getContributors());
			}
		}
		return sb.toString();
	}

	private static int phase(Board b, long now)
	{
		return !b.started(now) ? 0 : b.ended(now) ? 2 : 1;
	}

	/** Updates the countdown without rebuilding the panel. */
	void tickClock(long now)
	{
		if (view == null)
		{
			return;
		}
		Board b = view.getBoard();
		if (drawnPhase >= 0 && phase(b, now) != drawnPhase)
		{
			// The bingo just started or ended: redraw so the lock note and status update.
			drawnPhase = phase(b, now);
			plugin.refreshPanels();
		}
		if (!b.started(now))
		{
			clockLabel.setText("Starts in " + duration(b.getStartMillis() - now));
		}
		else if (b.getEndMillis() > 0 && !b.ended(now))
		{
			clockLabel.setText("Ends in " + duration(b.getEndMillis() - now));
		}
		else if (b.ended(now))
		{
			clockLabel.setText("Bingo over");
		}
		else
		{
			clockLabel.setText("");
		}
	}

	private void renderBoard(BingoView v)
	{
		Board b = v.getBoard();
		long now = v.getNow();
		Standings.TeamResult shown = v.getShown();
		boolean mineShown = shown != null && Objects.equals(shown.getKey(), v.getMyTeam());
		boardContent.removeAll();

		// Banner
		JPanel banner = box(new Color(42, 33, 22), new Color(92, 67, 32));
		JLabel title = new JLabel(wrap(esc(b.getName()), textWidth));
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		banner.add(title);
		if (shown != null)
		{
			JLabel sum = small((v.isLive() ? shown.getName() + ": " : "") + shown.getDone() + " / " + filled(b) + " squares · "
				+ shown.getLines() + " line" + (shown.getLines() == 1 ? "" : "s") + " · " + shown.getPoints() + " pts",
				new Color(224, 201, 166));
			banner.add(sum);
		}
		clockLabel.setForeground(Color.WHITE);
		clockLabel.setFont(FontManager.getRunescapeBoldFont());
		banner.add(clockLabel);
		add(boardContent, banner);

		// Prize
		if (b.hasPrize())
		{
			JPanel prize = box(new Color(40, 40, 40), GOLD);
			JPanel row = new JPanel(new BorderLayout(8, 0));
			row.setOpaque(false);
			JLabel icon = new JLabel();
			icon.setIcon(new ImageIcon(itemImage(b.isBond() ? ItemID.OSRS_BOND : ItemID.COINS)));
			row.add(icon, BorderLayout.WEST);
			JPanel text = new JPanel(new GridLayout(0, 1));
			text.setOpaque(false);
			JLabel p = new JLabel("Prize: " + ClanBingoPlugin.prizeText(b, b.getPrizeTotal()));
			p.setForeground(GOLD);
			p.setFont(FontManager.getRunescapeBoldFont());
			text.add(p);
			String split = splitText(b);
			if (!split.isEmpty())
			{
				text.add(small(split, new Color(208, 196, 154)));
			}
			row.add(text, BorderLayout.CENTER);
			prize.add(row);
			add(boardContent, prize);
		}

		// Live status
		if (v.isLive())
		{
			statusLabel.setFont(FontManager.getRunescapeSmallFont());
			add(boardContent, statusLabel);
		}
		if (!b.started(now))
		{
			add(boardContent, note("Board locked until " + show(b.getStartMillis()) + ". Kills, drops and XP before then don't count.",
				new Color(29, 42, 58), new Color(66, 165, 245)));
		}
		else if (b.ended(now))
		{
			add(boardContent, results(v));
		}

		// Team picker
		if (v.getTeams().size() > 1)
		{
			JComboBox<String> teamBox = new JComboBox<>();
			for (Standings.TeamResult t : v.getTeams())
			{
				teamBox.addItem("#" + t.getRank() + " " + t.getName() + (Objects.equals(t.getKey(), v.getMyTeam()) ? " (you)" : "")
					+ " · " + t.getPoints() + " pts");
			}
			if (shown != null)
			{
				teamBox.setSelectedIndex(v.getTeams().indexOf(shown));
			}
			teamBox.addActionListener(e -> plugin.showTeam(v.getTeams().get(teamBox.getSelectedIndex()).getKey()));
			add(boardContent, teamBox);
		}
		if (v.isLive() && v.getMyTeam() == null)
		{
			JButton join = button("Pick your team to start", () -> cards.show(root, TEAMS_VIEW));
			join.setForeground(GOLD);
			add(boardContent, join);
		}

		// Wildcard
		if (v.getWildcardsLeft() > 0 && b.isPetWildcards())
		{
			JButton wc = button(wildcardMode ? "Pick a square for your wildcard (click here to cancel)"
				: "Pet wildcard ready (" + v.getWildcardsLeft() + "): click to use", () ->
			{
				wildcardMode = !wildcardMode;
				lastSignature = null;
				render(view);
			});
			wc.setBackground(new Color(58, 47, 11));
			wc.setForeground(GOLD);
			add(boardContent, wc);
		}
		else
		{
			wildcardMode = false;
		}

		// Approvals
		if (v.isHost() && !v.getPending().isEmpty())
		{
			JButton ap = button("Approvals waiting: " + v.getPending().size(), this::showApprovals);
			ap.setForeground(new Color(144, 202, 249));
			add(boardContent, ap);
		}

		// Grid
		int size = b.getSize();
		JPanel grid = new JPanel(new GridLayout(size, size, 3, 3));
		grid.setOpaque(false);
		int width = contentWidth - 16;
		int cell = (width - 3 * (size - 1)) / size;
		grid.setPreferredSize(new Dimension(width, cell * size + 3 * (size - 1)));
		grid.setMaximumSize(grid.getPreferredSize());
		for (int i = 0; i < size * size; i++)
		{
			Standings.Square sq = shown != null && i < shown.getSquares().size() ? shown.getSquares().get(i) : null;
			grid.add(cell(i, sq, b, mineShown));
		}
		add(boardContent, grid);
		if (!mineShown && shown != null && v.isLive())
		{
			add(boardContent, small("You're looking at " + shown.getName() + "'s board.", ColorScheme.LIGHT_GRAY_COLOR));
		}

		// Buttons
		JPanel buttons = new JPanel(new GridLayout(0, popout ? 4 : 2, 4, 4));
		buttons.setOpaque(false);
		if (!popout)
		{
			JButton big = button("Pop out big board", plugin::openPopout);
			big.setForeground(GOLD);
			buttons.add(big);
		}
		if (v.isHost())
		{
			buttons.add(button("New board", this::newBoard));
			buttons.add(button("Random fill", this::randomFill));
			buttons.add(button("Board settings", this::settings));
		}
		buttons.add(button("Teams & scores", () -> cards.show(root, TEAMS_VIEW)));
		buttons.add(button("Share code", this::shareCode));
		buttons.add(button("Import code", this::importCode));
		buttons.add(button("Reset my progress", () ->
		{
			if (confirm("Clear your own progress on this board?"))
			{
				plugin.resetMyProgress();
			}
		}));
		if (v.isLive())
		{
			buttons.add(button("Leave live board", () ->
			{
				if (confirm("Leave the live board? You can join again with its code."))
				{
					plugin.leaveLive();
				}
			}));
		}
		else
		{
			JButton live = button("Go live with clan", () ->
			{
				if (confirm("Put this board online so your clan can join with a code? You'll be the host."))
				{
					String err = plugin.goLive();
					if (err != null)
					{
						message(err);
					}
				}
			});
			live.setForeground(ORANGE);
			buttons.add(live);
		}
		add(boardContent, buttons);

		// Square list
		if (shown != null)
		{
			JLabel head = small("SQUARES", ColorScheme.LIGHT_GRAY_COLOR);
			add(boardContent, head);
			boolean any = false;
			for (Standings.Square sq : shown.getSquares())
			{
				if (!sq.isEmpty())
				{
					any = true;
					add(boardContent, squareRow(sq, b, mineShown));
				}
			}
			if (!any)
			{
				add(boardContent, small(v.isHost() ? "Click a square to pick a task, or press Random fill."
					: "The host hasn't picked any tasks yet.", ColorScheme.LIGHT_GRAY_COLOR));
			}
		}
	}

	private Component cell(int index, Standings.Square sq, Board b, boolean mineShown)
	{
		JComponent c;
		boolean wildcardTarget = wildcardMode && mineShown && sq != null && !sq.isEmpty() && !sq.isCompleted() && !sq.isPending();
		if (sq == null || sq.isEmpty())
		{
			c = new SquareCell(null, EMPTY, new Color(22, 22, 22), view.isHost() ? "+" : "", false, false);
			c.setToolTipText(view.isHost() ? "Empty: click to pick a task" : "Empty square");
		}
		else
		{
			BingoTask t = sq.getTask();
			Color bg = sq.isCompleted() ? DONE : sq.isPending() ? PENDING : sq.getProgress() > 0 ? STARTED : new Color(63, 63, 63);
			Color edge = wildcardTarget ? GOLD : sq.isCompleted() ? DONE_EDGE : sq.isPending() ? new Color(144, 202, 249)
				: sq.getProgress() > 0 ? STARTED_EDGE : new Color(22, 22, 22);
			String label = sq.isCompleted() ? "✔" : sq.isPending() ? "?" : percent(sq) + "%";
			c = new SquareCell(taskImage(t), bg, edge, label, !sq.isCompleted() && sq.getProgress() == 0, wildcardTarget);
			c.setToolTipText("<html><b>" + esc(t.getName()) + "</b><br>" + progressText(sq) + "</html>");
		}
		c.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				clickSquare(index, sq, mineShown, c, e);
			}
		});
		return c;
	}

	private JPanel squareRow(Standings.Square sq, Board b, boolean mineShown)
	{
		JPanel row = new JPanel(new BorderLayout(6, 2));
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(new EmptyBorder(4, 4, 4, 6));
		JLabel icon = new JLabel();
		Image img = taskImage(sq.getTask());
		if (img != null)
		{
			icon.setIcon(new ImageIcon(img));
		}
		icon.setPreferredSize(new Dimension(36, 32));
		row.add(icon, BorderLayout.WEST);
		JPanel right = new JPanel(new BorderLayout(0, 2));
		right.setOpaque(false);
		JLabel name = new JLabel(wrap(esc((sq.getIndex() + 1) + ". " + sq.getTask().getName()), textWidth - 34));
		name.setForeground(sq.isCompleted() ? DONE_EDGE : Color.WHITE);
		right.add(name, BorderLayout.NORTH);
		JProgressBar bar = new JProgressBar(0, 100);
		bar.setValue(sq.isCompleted() ? 100 : percent(sq));
		bar.setStringPainted(true);
		bar.setString(progressText(sq));
		bar.setForeground(sq.isCompleted() ? DONE : sq.isPending() ? PENDING : STARTED);
		bar.setPreferredSize(new Dimension(10, 14));
		right.add(bar, BorderLayout.SOUTH);
		row.add(right, BorderLayout.CENTER);
		row.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				clickSquare(sq.getIndex(), sq, mineShown, row, e);
			}
		});
		return row;
	}

	private void clickSquare(int index, Standings.Square sq, boolean mineShown, Component src, MouseEvent e)
	{
		if (sq == null || sq.isEmpty())
		{
			if (view.isHost())
			{
				openPicker(index);
			}
			return;
		}
		if (wildcardMode && mineShown && !sq.isCompleted() && !sq.isPending())
		{
			if (confirm("Use a pet wildcard on \"" + sq.getTask().getName() + "\"?"
				+ (view.isHost() ? "" : "\nThe host will approve it.")))
			{
				wildcardMode = false;
				String err = plugin.markDone(index, true);
				if (err != null)
				{
					message(err);
				}
			}
			return;
		}
		JPopupMenu menu = new JPopupMenu();
		menu.add(item("Details and proof", () -> details(sq)));
		if (mineShown && !sq.isCompleted() && !sq.isPending() && view.getBoard().running(System.currentTimeMillis()))
		{
			menu.add(item(view.isHost() ? "Mark done" : "Mark done (host approves)", () ->
			{
				String err = plugin.markDone(index, false);
				if (err != null)
				{
					message(err);
				}
			}));
		}
		if (view.isHost())
		{
			if (sq.getMark() != null && view.getShown() != null)
			{
				String team = view.getShown().getKey();
				if (sq.isPending())
				{
					menu.add(item("Approve", () -> plugin.review(team, sq.getTaskId(), true)));
					menu.add(item("Reject", () -> plugin.review(team, sq.getTaskId(), false)));
				}
				else
				{
					menu.add(item("Undo hand tick", () -> plugin.review(team, sq.getTaskId(), false)));
				}
			}
			menu.add(item("Change task", () -> openPicker(index)));
			menu.add(item("Clear square", () -> plugin.setTask(index, null)));
		}
		menu.show(src, e.getX(), e.getY());
	}

	private void details(Standings.Square sq)
	{
		JPanel p = new JPanel();
		p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
		BingoTask t = sq.getTask();
		JLabel name = new JLabel(html("<b>" + esc(t.getName()) + "</b>"));
		Image img = taskImage(t);
		if (img != null)
		{
			name.setIcon(new ImageIcon(img));
		}
		p.add(name);
		p.add(new JLabel(t.getCategory() + " · " + typeLabel(t.getType())));
		p.add(new JLabel("Progress: " + progressText(sq)));
		if (!sq.getContributors().isEmpty())
		{
			p.add(Box.createVerticalStrut(6));
			p.add(new JLabel("Who helped:"));
			for (Map.Entry<String, Long> c : sq.getContributors().entrySet())
			{
				p.add(new JLabel("  " + c.getKey() + ": " + NUM.format(c.getValue())));
			}
		}
		if (sq.getMark() != null)
		{
			p.add(Box.createVerticalStrut(6));
			p.add(new JLabel((sq.getMark().isWildcard() ? "Pet wildcard" : "Ticked by hand") + " by " + sq.getMark().getBy()
				+ (sq.getMark().approved() ? " (approved)" : " (waiting for host)")));
		}
		JLabel proof = new JLabel(view.isLive() ? "Loading proof screenshot…" : "Proof screenshots are kept on live boards.");
		p.add(Box.createVerticalStrut(6));
		p.add(proof);
		if (view.isLive() && view.getShown() != null)
		{
			plugin.fetchProof(view.getShown().getKey(), sq.getTaskId(), image ->
			{
				if (image == null)
				{
					proof.setText("No proof screenshot for this square yet.");
					return;
				}
				int w = Math.min(480, image.getWidth());
				Image scaled = image.getScaledInstance(w, image.getHeight() * w / image.getWidth(), Image.SCALE_SMOOTH);
				proof.setText("");
				proof.setIcon(new ImageIcon(scaled));
				Component win = javax.swing.SwingUtilities.getWindowAncestor(proof);
				if (win != null)
				{
					((java.awt.Window) win).pack();
				}
			});
		}
		JOptionPane.showMessageDialog(this, p, "Square", JOptionPane.PLAIN_MESSAGE);
	}

	private void showApprovals()
	{
		List<BingoView.Pending> list = view.getPending();
		if (list.isEmpty())
		{
			return;
		}
		String[] names = new String[list.size()];
		for (int i = 0; i < list.size(); i++)
		{
			BingoView.Pending p = list.get(i);
			names[i] = p.getTeamName() + ": " + p.getSquare().getTask().getName() + " (by " + p.getSquare().getMark().getBy()
				+ (p.getSquare().getMark().isWildcard() ? ", pet wildcard" : "") + ")";
		}
		Object pick = JOptionPane.showInputDialog(this, "Pick one to check:", "Approvals", JOptionPane.PLAIN_MESSAGE,
			null, names, names[0]);
		if (pick == null)
		{
			return;
		}
		BingoView.Pending p = list.get(java.util.Arrays.asList(names).indexOf(pick));
		JPanel content = new JPanel(new BorderLayout(0, 6));
		content.add(new JLabel(html(esc(pick.toString()))), BorderLayout.NORTH);
		JLabel proof = new JLabel("Loading proof screenshot…");
		content.add(proof, BorderLayout.CENTER);
		plugin.fetchProof(p.getTeamKey(), p.getSquare().getTaskId(), image ->
		{
			if (image == null)
			{
				proof.setText("No proof screenshot was sent.");
				return;
			}
			int w = Math.min(480, image.getWidth());
			proof.setText("");
			proof.setIcon(new ImageIcon(image.getScaledInstance(w, image.getHeight() * w / image.getWidth(), Image.SCALE_SMOOTH)));
			Component win = javax.swing.SwingUtilities.getWindowAncestor(proof);
			if (win != null)
			{
				((java.awt.Window) win).pack();
			}
		});
		int choice = JOptionPane.showOptionDialog(this, content, "Approve this square?", JOptionPane.DEFAULT_OPTION,
			JOptionPane.PLAIN_MESSAGE, null, new String[]{"Approve", "Reject", "Decide later"}, "Approve");
		if (choice == 0 || choice == 1)
		{
			plugin.review(p.getTeamKey(), p.getSquare().getTaskId(), choice == 0);
		}
	}

	private JPanel results(BingoView v)
	{
		JPanel box = box(new Color(58, 47, 11), GOLD);
		JLabel t = new JLabel("Bingo over! Final results");
		t.setForeground(GOLD);
		t.setFont(FontManager.getRunescapeBoldFont());
		box.add(t);
		List<Standings.TeamResult> ranked = new ArrayList<>(v.getTeams());
		ranked.sort((a, c) -> Integer.compare(a.getRank(), c.getRank()));
		Board b = v.getBoard();
		for (Standings.TeamResult r : ranked)
		{
			String prize = r.getRank() <= 3 && b.hasPrize() && !b.getPrizeSplit().get(r.getRank() - 1).trim().isEmpty()
				? " · " + ClanBingoPlugin.prizeText(b, b.getPrizeSplit().get(r.getRank() - 1)) : "";
			box.add(small(ordinal(r.getRank()) + " · " + r.getName() + " (" + r.getPoints() + " pts)" + prize, Color.WHITE));
		}
		return box;
	}

	// =====================================================================
	// Teams view
	// =====================================================================

	private void renderTeams(BingoView v)
	{
		teamsContent.removeAll();
		add(teamsContent, button("Back to board", () -> cards.show(root, BOARD_VIEW)));
		JLabel title = new JLabel("Teams & scores");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		add(teamsContent, title);
		add(teamsContent, small("1 point per square, +" + Standings.POINTS_PER_LINE + " per full line, +"
			+ Standings.POINTS_FULL_BOARD + " for the whole board.", ColorScheme.LIGHT_GRAY_COLOR));
		if (!v.isLive())
		{
			add(teamsContent, small("Teams work on a live board. Press \"Go live with clan\" on the board to start one,"
				+ " then add teams here.", ColorScheme.LIGHT_GRAY_COLOR));
		}
		List<Standings.TeamResult> ranked = new ArrayList<>(v.getTeams());
		ranked.sort((a, c) -> Integer.compare(a.getRank(), c.getRank()));
		for (Standings.TeamResult t : ranked)
		{
			Color color = parseColor(t.getColor());
			JPanel card = box(ColorScheme.DARKER_GRAY_COLOR, Objects.equals(t.getKey(), v.getMyTeam()) ? ORANGE : new Color(51, 51, 51));
			JLabel name = new JLabel("#" + t.getRank() + "  " + t.getName() + (Objects.equals(t.getKey(), v.getMyTeam()) ? " (you)" : ""));
			name.setForeground(color);
			name.setFont(FontManager.getRunescapeBoldFont());
			card.add(name);
			card.add(small(t.getPoints() + " pts · " + t.getDone() + " squares · " + t.getLines() + " lines"
				+ (t.getWildcardsLeft() > 0 ? " · " + t.getWildcardsLeft() + " wildcard" + (t.getWildcardsLeft() == 1 ? "" : "s") : ""),
				new Color(224, 201, 166)));
			if (v.isLive())
			{
				card.add(small(t.getMembers().isEmpty() ? "No players yet" : "Players: " + String.join(", ", t.getMembers()),
					ColorScheme.LIGHT_GRAY_COLOR));
			}
			JPanel row = new JPanel(new GridLayout(1, 0, 4, 0));
			row.setOpaque(false);
			row.add(button("View board", () ->
			{
				plugin.showTeam(t.getKey());
				cards.show(root, BOARD_VIEW);
			}));
			if (v.isLive() && !Objects.equals(t.getKey(), v.getMyTeam()))
			{
				row.add(button("Join", () ->
				{
					if (v.getMe() == null)
					{
						message("Log in to the game first.");
					}
					else if (v.getMyTeam() == null || confirm("Switch to " + t.getName() + "? Your progress goes with you."))
					{
						plugin.joinTeam(t.getKey());
						cards.show(root, BOARD_VIEW);
					}
				}));
			}
			row.setAlignmentX(Component.LEFT_ALIGNMENT);
			card.add(row);
			add(teamsContent, card);
		}
		if (v.isLive() && v.isHost())
		{
			add(teamsContent, button("Add team", () ->
			{
				String n = JOptionPane.showInputDialog(this, "Team name:", "Team " + (v.getTeams().size() + 1));
				if (n != null && !n.trim().isEmpty())
				{
					plugin.addTeam(n.trim());
				}
			}));
		}
	}

	// =====================================================================
	// Picker
	// =====================================================================

	private JPanel buildPicker()
	{
		JPanel view = new JPanel(new BorderLayout(0, 6));
		view.setBorder(new EmptyBorder(8, 8, 8, 8));
		JPanel top = new JPanel(new GridLayout(0, 1, 0, 4));
		top.add(button("Back to board", () -> cards.show(root, BOARD_VIEW)));
		pickerTitle.setForeground(Color.WHITE);
		top.add(pickerTitle);

		CardLayout tabs = new CardLayout();
		JPanel tabBody = new JPanel(tabs);
		JPanel tabRow = new JPanel(new GridLayout(1, 2, 2, 0));
		JButton listTab = new JButton("Task list");
		JButton customTab = new JButton("Custom task");
		listTab.addActionListener(e ->
		{
			tabs.show(tabBody, "list");
			listTab.setForeground(ORANGE);
			customTab.setForeground(Color.WHITE);
		});
		customTab.addActionListener(e ->
		{
			tabs.show(tabBody, "custom");
			customTab.setForeground(ORANGE);
			listTab.setForeground(Color.WHITE);
		});
		listTab.setForeground(ORANGE);
		tabRow.add(listTab);
		tabRow.add(customTab);
		top.add(tabRow);

		tabBody.add(buildList(), "list");
		tabBody.add(buildCustom(), "custom");
		view.add(top, BorderLayout.NORTH);
		view.add(tabBody, BorderLayout.CENTER);
		return view;
	}

	private JPanel buildList()
	{
		JPanel p = new JPanel(new BorderLayout(0, 4));
		JPanel top = new JPanel(new GridLayout(0, 1, 0, 4));
		search.setIcon(IconTextField.Icon.SEARCH);
		search.setPreferredSize(new Dimension(contentWidth - 16, 30));
		search.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		search.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				filter();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				filter();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				filter();
			}
		});
		category.addItem(ALL);
		for (String c : library.categories())
		{
			category.addItem(c);
		}
		category.addActionListener(e -> filter());
		top.add(search);
		top.add(category);
		p.add(top, BorderLayout.NORTH);

		resultList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		resultList.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		resultList.setCellRenderer(new DefaultListCellRenderer()
		{
			@Override
			public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus)
			{
				BingoTask t = (BingoTask) value;
				String text = "<html><div style='width:140px'>" + esc(t.getName())
					+ "<br><font color='#9a9a9a'>" + t.getCategory() + " · " + typeLabel(t.getType()) + "</font></div></html>";
				JLabel l = (JLabel) super.getListCellRendererComponent(list, text, index, selected, focus);
				Image img = taskImage(t);
				l.setIcon(img == null ? null : new ImageIcon(img));
				l.setIconTextGap(6);
				l.setBorder(new EmptyBorder(3, 3, 3, 3));
				return l;
			}
		});
		resultList.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				BingoTask t = resultList.getSelectedValue();
				if (t != null)
				{
					pick(t.getId());
				}
			}
		});
		JScrollPane sp = new JScrollPane(resultList);
		sp.getVerticalScrollBar().setUnitIncrement(16);
		p.add(sp, BorderLayout.CENTER);
		return p;
	}

	private JPanel buildCustom()
	{
		JPanel p = new JPanel();
		p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
		p.setBorder(new EmptyBorder(6, 0, 0, 0));
		for (BossInfo b : library.bosses())
		{
			customBoss.addItem(b);
		}
		customBoss.setRenderer(new DefaultListCellRenderer()
		{
			@Override
			public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus)
			{
				JLabel l = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focus);
				BossInfo b = (BossInfo) value;
				if (b != null && b.getIcon() != null)
				{
					l.setIcon(new ImageIcon(itemImage(b.getIcon())));
				}
				return l;
			}
		});
		p.add(small("1. What kind", ColorScheme.LIGHT_GRAY_COLOR));
		p.add(customKind);
		p.add(Box.createVerticalStrut(6));
		JLabel which = small("2. Which boss", ColorScheme.LIGHT_GRAY_COLOR);
		p.add(which);
		p.add(customBoss);
		p.add(customSkill);
		p.add(Box.createVerticalStrut(6));
		p.add(small("3. How many", ColorScheme.LIGHT_GRAY_COLOR));
		p.add(customAmount);
		customPresets.setOpaque(false);
		p.add(customPresets);
		p.add(Box.createVerticalStrut(8));
		JPanel preview = box(new Color(42, 33, 22), new Color(92, 67, 32));
		preview.add(small("Square will say", new Color(224, 201, 166)));
		customPreview.setForeground(Color.WHITE);
		customPreview.setFont(FontManager.getRunescapeBoldFont());
		preview.add(customPreview);
		p.add(preview);
		p.add(Box.createVerticalStrut(6));
		JButton add = button("Add to square", () ->
		{
			String id = customId();
			if (id != null)
			{
				pick(id);
			}
		});
		add.setBackground(DONE);
		p.add(add);
		for (Component c : p.getComponents())
		{
			((JComponent) c).setAlignmentX(Component.LEFT_ALIGNMENT);
		}

		Runnable update = () ->
		{
			int kind = customKind.getSelectedIndex();
			which.setText(kind == 2 ? "2. Which skill" : "2. Which boss");
			customBoss.setVisible(kind != 2);
			customSkill.setVisible(kind == 2);
			BingoTask t = library.get(customId());
			customPreview.setText(t == null ? (kind == 1 ? "That boss has no uniques listed" : "") : html(esc(t.getName())));
			p.revalidate();
		};
		customKind.addActionListener(e ->
		{
			int kind = customKind.getSelectedIndex();
			long[] presets = kind == 0 ? new long[]{10, 25, 50, 100, 250, 500} : kind == 1 ? new long[]{1, 2, 3, 5, 10, 20}
				: new long[]{100_000, 250_000, 500_000, 1_000_000, 2_500_000, 5_000_000};
			customAmount.setValue((int) presets[kind == 2 ? 3 : 2]);
			customPresets.removeAll();
			for (long n : presets)
			{
				customPresets.add(button(TaskLibrary.shortNumber(n), () -> customAmount.setValue((int) n)));
			}
			update.run();
		});
		customBoss.addActionListener(e -> update.run());
		customSkill.addActionListener(e -> update.run());
		customAmount.addChangeListener(e -> update.run());
		customKind.setSelectedIndex(0);
		JPanel wrap = new JPanel(new BorderLayout());
		wrap.add(p, BorderLayout.NORTH);
		return wrap;
	}

	private String customId()
	{
		long n = ((Number) customAmount.getValue()).longValue();
		switch (customKind.getSelectedIndex())
		{
			case 0:
				return customBoss.getSelectedItem() == null ? null : TaskLibrary.customKcId((BossInfo) customBoss.getSelectedItem(), n);
			case 1:
				return customBoss.getSelectedItem() == null ? null : TaskLibrary.customDropId((BossInfo) customBoss.getSelectedItem(), n);
			default:
				return TaskLibrary.customXpId((String) customSkill.getSelectedItem(), n);
		}
	}

	private void pick(String taskId)
	{
		if (library.get(taskId) == null)
		{
			return;
		}
		if (view != null && view.getBoard().contains(taskId))
		{
			message("That task is already on the board.");
			return;
		}
		if (pickingIndex >= 0)
		{
			plugin.setTask(pickingIndex, taskId);
		}
		cards.show(root, BOARD_VIEW);
	}

	private void openPicker(int index)
	{
		pickingIndex = index;
		pickerTitle.setText("Pick a task for square " + (index + 1));
		search.setText("");
		filter();
		cards.show(root, PICKER_VIEW);
		search.requestFocusInWindow();
	}

	private void filter()
	{
		String cat = (String) category.getSelectedItem();
		results.clear();
		for (BingoTask t : library.search(search.getText(), ALL.equals(cat) ? null : cat))
		{
			if (view == null || !view.getBoard().contains(t.getId()))
			{
				results.addElement(t);
			}
		}
	}

	// =====================================================================
	// Buttons
	// =====================================================================

	private void newBoard()
	{
		Integer[] sizes = {3, 4, 5, 6, 7};
		Object size = JOptionPane.showInputDialog(this, "Board size (squares per side):", "New board",
			JOptionPane.PLAIN_MESSAGE, null, sizes, 5);
		if (size == null || !confirm("This clears the board" + (view.isLive() ? " for everyone" : "") + ". Continue?"))
		{
			return;
		}
		String name = JOptionPane.showInputDialog(this, "Board name:", view.getBoard().getName());
		plugin.newBoard(name == null || name.trim().isEmpty() ? view.getBoard().getName() : name.trim(), (Integer) size);
	}

	private void randomFill()
	{
		List<String> options = new ArrayList<>();
		options.add(ALL);
		options.addAll(library.categories());
		Object choice = JOptionPane.showInputDialog(this, "Fill empty squares with random tasks from:", "Random fill",
			JOptionPane.PLAIN_MESSAGE, null, options.toArray(), ALL);
		if (choice != null)
		{
			plugin.fillRandom(ALL.equals(choice) ? null : (String) choice);
		}
	}

	private void settings()
	{
		Board b = view.getBoard();
		JTextField name = new JTextField(b.getName());
		JSpinner size = new JSpinner(new SpinnerNumberModel(b.getSize(), Board.MIN_SIZE, Board.MAX_SIZE, 1));
		JRadioButton gold = new JRadioButton("Gold", !b.isBond());
		JRadioButton bond = new JRadioButton("Bonds", b.isBond());
		ButtonGroup g = new ButtonGroup();
		g.add(gold);
		g.add(bond);
		JTextField total = new JTextField(b.getPrizeTotal());
		JTextField p1 = new JTextField(b.getPrizeSplit().get(0));
		JTextField p2 = new JTextField(b.getPrizeSplit().get(1));
		JTextField p3 = new JTextField(b.getPrizeSplit().get(2));
		JTextField start = new JTextField(b.getStartMillis() > 0 ? WHEN.format(local(b.getStartMillis())) : "");
		JTextField end = new JTextField(b.getEndMillis() > 0 ? WHEN.format(local(b.getEndMillis())) : "");
		JCheckBox pets = new JCheckBox("A pet = a wildcard square", b.isPetWildcards());

		JPanel f = new JPanel(new GridLayout(0, 1, 0, 2));
		f.add(new JLabel("Board name"));
		f.add(name);
		f.add(new JLabel("Squares per side (3 to 7)"));
		f.add(size);
		f.add(new JLabel("Prize"));
		JPanel kind = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		kind.add(gold);
		kind.add(bond);
		f.add(kind);
		f.add(new JLabel("Total prize (e.g. 100M, or 6 for bonds). Blank = no prize"));
		f.add(total);
		f.add(new JLabel("1st / 2nd / 3rd place"));
		JPanel split = new JPanel(new GridLayout(1, 3, 4, 0));
		split.add(p1);
		split.add(p2);
		split.add(p3);
		f.add(split);
		f.add(new JLabel("Starts (yyyy-mm-dd hh:mm, your time). Blank = now"));
		f.add(start);
		f.add(new JLabel("Ends (yyyy-mm-dd hh:mm, your time). Blank = never"));
		f.add(end);
		f.add(pets);

		while (true)
		{
			int ok = JOptionPane.showConfirmDialog(this, f, "Board settings", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
			if (ok != JOptionPane.OK_OPTION)
			{
				return;
			}
			Board s = new Board();
			s.setName(name.getText().trim().isEmpty() ? b.getName() : name.getText().trim());
			s.setSize((Integer) size.getValue());
			s.setPrizeKind(bond.isSelected() ? "bond" : "gold");
			s.setPrizeTotal(total.getText().trim());
			List<String> sp = new ArrayList<>();
			sp.add(p1.getText().trim());
			sp.add(p2.getText().trim());
			sp.add(p3.getText().trim());
			s.setPrizeSplit(sp);
			s.setPetWildcards(pets.isSelected());
			try
			{
				s.setStartMillis(parseWhen(start.getText()));
				s.setEndMillis(parseWhen(end.getText()));
			}
			catch (DateTimeParseException e)
			{
				message("Write times like 2026-12-11 18:00 (24-hour clock).");
				continue;
			}
			if (s.getStartMillis() > 0 && s.getEndMillis() > 0 && s.getEndMillis() <= s.getStartMillis())
			{
				message("The end time has to be after the start time.");
				continue;
			}
			if (s.getSize() < b.getSize() && !confirm("Making the board smaller removes the squares that no longer fit. Continue?"))
			{
				continue;
			}
			plugin.updateSettings(s);
			return;
		}
	}

	private void shareCode()
	{
		String code = plugin.shareCode();
		Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(code), null);
		message(view.isLive()
			? "Live board code copied. Post it in your clan Discord.\nClan members turn on \"Live board sync\" in the plugin settings,\nthen press Import code and paste it."
			: "Board code copied. Others press Import code and paste it to get the same board.");
	}

	private void importCode()
	{
		String code = JOptionPane.showInputDialog(this, "Paste a board code:");
		if (code == null || code.trim().isEmpty())
		{
			return;
		}
		if (!confirm("This replaces the board you have now. Continue?"))
		{
			return;
		}
		String err = plugin.importCode(code);
		if (err != null)
		{
			message(err);
		}
	}

	// =====================================================================
	// Pictures
	// =====================================================================

	/** The game picture for a task: the item (or pet), or the skill icon. Null if none. */
	private Image taskImage(BingoTask t)
	{
		if (t == null)
		{
			return null;
		}
		if (t.getSkillIcon() != null)
		{
			Image img = imageCache.get("skill:" + t.getSkillIcon());
			if (img == null)
			{
				try
				{
					img = skillIconManager.getSkillImage(Skill.valueOf(t.getSkillIcon().toUpperCase(Locale.ROOT)), false);
					imageCache.put("skill:" + t.getSkillIcon(), img);
				}
				catch (IllegalArgumentException e)
				{
					return null;
				}
			}
			return img;
		}
		return t.getIconItemId() == null ? null : itemImage(t.getIconItemId());
	}

	private Image itemImage(int itemId)
	{
		return imageCache.computeIfAbsent("item:" + itemId, k ->
		{
			AsyncBufferedImage img = itemManager.getImage(itemId);
			img.onLoaded(this::repaint);
			return img;
		});
	}

	// =====================================================================
	// Small helpers
	// =====================================================================

	private static void add(JPanel parent, Component c)
	{
		if (c instanceof JComponent)
		{
			((JComponent) c).setAlignmentX(Component.LEFT_ALIGNMENT);
		}
		parent.add(c);
		parent.add(Box.createVerticalStrut(6));
	}

	private static JPanel box(Color bg, Color edge)
	{
		JPanel p = new JPanel();
		p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
		p.setBackground(bg);
		p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(edge), new EmptyBorder(6, 8, 6, 8)));
		return p;
	}

	private JPanel note(String text, Color bg, Color edge)
	{
		JPanel p = box(bg, edge);
		p.add(small(text, Color.WHITE));
		return p;
	}

	private JLabel small(String text, Color color)
	{
		JLabel l = new JLabel(wrap(esc(text), textWidth));
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(color);
		return l;
	}

	private static JButton button(String text, Runnable action)
	{
		JButton b = new JButton(html(esc(text)));
		b.setFocusPainted(false);
		b.setFont(FontManager.getRunescapeSmallFont());
		b.setMargin(new java.awt.Insets(4, 2, 4, 2));
		b.addActionListener(e -> action.run());
		return b;
	}

	private static JMenuItem item(String text, Runnable action)
	{
		JMenuItem i = new JMenuItem(text);
		i.addActionListener(e -> action.run());
		return i;
	}

	private boolean confirm(String message)
	{
		return JOptionPane.showConfirmDialog(this, message, "OSRS Outcasts Bingo", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
	}

	private void message(String message)
	{
		JOptionPane.showMessageDialog(this, message, "OSRS Outcasts Bingo", JOptionPane.INFORMATION_MESSAGE);
	}

	private static int filled(Board b)
	{
		int n = 0;
		for (int i = 0; i < b.getTasks().size(); i++)
		{
			n += b.taskAt(i) != null ? 1 : 0;
		}
		return n;
	}

	private static int percent(Standings.Square sq)
	{
		return sq.isCompleted() ? 100 : (int) Math.min(99, sq.getProgress() * 100 / sq.getTask().getAmount());
	}

	private static String progressText(Standings.Square sq)
	{
		if (sq.isCompleted())
		{
			return "Done";
		}
		if (sq.isPending())
		{
			return "Waiting for host";
		}
		if (sq.getTask().getType() == TaskType.MANUAL)
		{
			return "Tick off by hand";
		}
		return NUM.format(sq.getProgress()) + " / " + NUM.format(sq.getTask().getAmount());
	}

	private static String typeLabel(TaskType type)
	{
		switch (type)
		{
			case KC:
				return "auto (kill count)";
			case DROP:
				return "auto (loot)";
			case XP:
				return "auto (XP)";
			case CHAT:
				return "auto (game message)";
			default:
				return "tick by hand";
		}
	}

	private static String splitText(Board b)
	{
		List<String> parts = new ArrayList<>();
		String[] places = {"1st", "2nd", "3rd"};
		for (int i = 0; i < 3; i++)
		{
			String s = b.getPrizeSplit().get(i).trim();
			if (!s.isEmpty())
			{
				parts.add(places[i] + " " + s);
			}
		}
		return String.join(" · ", parts);
	}

	private static String ordinal(int n)
	{
		return n == 1 ? "1st" : n == 2 ? "2nd" : n == 3 ? "3rd" : n + "th";
	}

	private static String duration(long ms)
	{
		long sec = (Math.max(0, ms) + 999) / 1000;
		long d = sec / 86_400;
		long h = (sec / 3600) % 24;
		long min = (sec / 60) % 60;
		long s = sec % 60;
		return (d > 0 ? d + "d " : "") + (d > 0 || h > 0 ? h + "h " : "") + (d > 0 || h > 0 || min > 0 ? min + "m " : "")
			+ String.format("%02ds", s);
	}

	private static LocalDateTime local(long millis)
	{
		return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault());
	}

	private static String show(long millis)
	{
		return SHOW.format(local(millis));
	}

	private static long parseWhen(String text)
	{
		String t = text.trim();
		if (t.isEmpty())
		{
			return 0;
		}
		return LocalDateTime.parse(t, WHEN).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
	}

	private static Color parseColor(String hex)
	{
		try
		{
			return hex == null ? Color.WHITE : Color.decode(hex);
		}
		catch (NumberFormatException e)
		{
			return Color.WHITE;
		}
	}

	private static String html(String s)
	{
		return "<html>" + s + "</html>";
	}

	/** HTML text that wraps onto more lines instead of running past px pixels. */
	private static String wrap(String s, int px)
	{
		return "<html><div style='width:" + Math.round(px / 1.3f) + "px'>" + s + "</div></html>";
	}

	private static String esc(String s)
	{
		return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
