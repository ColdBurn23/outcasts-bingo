package com.clanbingo;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.IconTextField;

/** Sidebar panel: the bingo board, a task list, and the task picker. Swing thread only. */
class ClanBingoPanel extends PluginPanel
{
	private static final String BOARD_VIEW = "board";
	private static final String PICKER_VIEW = "picker";
	private static final String ALL = "All categories";
	private static final Color DONE = new Color(46, 125, 50);
	private static final Color STARTED = new Color(150, 110, 20);
	private static final NumberFormat NUM = NumberFormat.getIntegerInstance();

	private final ClanBingoPlugin plugin;
	private final TaskLibrary library;
	private final CardLayout cards = new CardLayout();
	private final JPanel root = new JPanel(cards);

	// Board view
	private final JLabel title = new JLabel();
	private final JLabel summary = new JLabel();
	private final JPanel grid = new JPanel();
	private final JPanel taskList = new JPanel();

	// Picker view
	private final JLabel pickerTitle = new JLabel();
	private final IconTextField search = new IconTextField();
	private final JComboBox<String> category = new JComboBox<>();
	private final DefaultListModel<BingoTask> results = new DefaultListModel<>();
	private final JList<BingoTask> resultList = new JList<>(results);
	private int pickingIndex = -1;

	private Board board;

	ClanBingoPanel(ClanBingoPlugin plugin, TaskLibrary library)
	{
		super(false);
		this.plugin = plugin;
		this.library = library;
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		root.add(buildBoardView(), BOARD_VIEW);
		root.add(buildPickerView(), PICKER_VIEW);
		add(root, BorderLayout.CENTER);
	}

	// ---------- Board view ----------

	private JPanel buildBoardView()
	{
		JPanel view = new JPanel(new BorderLayout());
		view.setBorder(new EmptyBorder(8, 8, 8, 8));

		JPanel top = new JPanel();
		top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		title.setToolTipText("Click to rename the board");
		title.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				String name = JOptionPane.showInputDialog(ClanBingoPanel.this, "Board name:", board.getName());
				if (name != null && !name.trim().isEmpty())
				{
					plugin.renameBoard(name.trim());
				}
			}
		});
		summary.setFont(FontManager.getRunescapeSmallFont());
		summary.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		top.add(title);
		top.add(summary);
		top.add(Box.createVerticalStrut(6));
		grid.setBackground(ColorScheme.DARK_GRAY_COLOR);
		grid.setAlignmentX(Component.LEFT_ALIGNMENT);
		title.setAlignmentX(Component.LEFT_ALIGNMENT);
		summary.setAlignmentX(Component.LEFT_ALIGNMENT);
		top.add(grid);
		top.add(Box.createVerticalStrut(6));
		JPanel buttons = buildButtons();
		buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
		top.add(buttons);
		top.add(Box.createVerticalStrut(8));

		taskList.setLayout(new BoxLayout(taskList, BoxLayout.Y_AXIS));
		JPanel listWrap = new JPanel(new BorderLayout());
		listWrap.add(taskList, BorderLayout.NORTH);
		JScrollPane scroll = new JScrollPane(listWrap);
		scroll.setBorder(null);
		scroll.getVerticalScrollBar().setUnitIncrement(16);

		view.add(top, BorderLayout.NORTH);
		view.add(scroll, BorderLayout.CENTER);
		return view;
	}

	private JPanel buildButtons()
	{
		JPanel p = new JPanel(new GridLayout(0, 2, 4, 4));
		p.add(button("New board", "Start a new empty board", this::newBoard));
		p.add(button("Random fill", "Put random tasks on every empty tile", this::randomFill));
		p.add(button("Share code", "Copy a code your clan can paste to get this board", this::shareCode));
		p.add(button("Import code", "Load a board from a code someone shared", this::importCode));
		p.add(button("Reset progress", "Keep the tasks, clear all progress", () ->
		{
			if (confirm("Clear all progress on this board?"))
			{
				plugin.resetProgress();
			}
		}));
		return p;
	}

	private static JButton button(String text, String tip, Runnable action)
	{
		JButton b = new JButton(text);
		b.setToolTipText(tip);
		b.setFocusPainted(false);
		b.addActionListener(e -> action.run());
		return b;
	}

	void render(Board b)
	{
		this.board = b;
		title.setText(b.getName());
		int filled = 0;
		for (Tile t : b.getTiles())
		{
			filled += t.getTaskId() != null ? 1 : 0;
		}
		summary.setText(b.completedCount() + " / " + filled + " tiles done, " + b.lineCount() + " bingo line"
			+ (b.lineCount() == 1 ? "" : "s"));

		int size = b.getSize();
		grid.removeAll();
		grid.setLayout(new GridLayout(size, size, 2, 2));
		int cell = (PANEL_WIDTH - 16 - 2 * (size - 1)) / size;
		grid.setMaximumSize(new Dimension(PANEL_WIDTH - 16, cell * size + 2 * (size - 1)));
		grid.setPreferredSize(grid.getMaximumSize());
		taskList.removeAll();
		for (int i = 0; i < b.getTiles().size(); i++)
		{
			Tile tile = b.getTiles().get(i);
			BingoTask task = library.get(tile.getTaskId());
			grid.add(tileCell(i, tile, task));
			if (task != null)
			{
				taskList.add(taskRow(i, tile, task));
				taskList.add(Box.createVerticalStrut(4));
			}
		}
		if (filled == 0)
		{
			JLabel hint = new JLabel("<html>Click a square to pick a task, or press Random fill.</html>");
			hint.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			taskList.add(hint);
		}
		revalidate();
		repaint();
	}

	private JLabel tileCell(int index, Tile tile, BingoTask task)
	{
		JLabel cell = new JLabel("", SwingConstants.CENTER);
		cell.setOpaque(true);
		cell.setFont(FontManager.getRunescapeSmallFont());
		cell.setBorder(BorderFactory.createLineBorder(ColorScheme.DARK_GRAY_COLOR.darker()));
		if (task == null)
		{
			cell.setText("+");
			cell.setForeground(ColorScheme.MEDIUM_GRAY_COLOR);
			cell.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			cell.setToolTipText("Empty: click to pick a task");
		}
		else
		{
			cell.setText(tile.isCompleted() ? "✔" : percent(tile, task) + "%");
			cell.setForeground(Color.WHITE);
			cell.setBackground(tile.isCompleted() ? DONE : tile.getProgress() > 0 ? STARTED : ColorScheme.MEDIUM_GRAY_COLOR);
			cell.setToolTipText("<html><b>" + escape(task.getName()) + "</b><br>" + progressText(tile, task)
				+ "<br>Click for options</html>");
		}
		cell.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (task == null)
				{
					openPicker(index);
				}
				else
				{
					tileMenu(index, tile).show(cell, e.getX(), e.getY());
				}
			}
		});
		return cell;
	}

	private JPanel taskRow(int index, Tile tile, BingoTask task)
	{
		JPanel row = new JPanel(new BorderLayout(0, 2));
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(new EmptyBorder(4, 6, 4, 6));
		JLabel name = new JLabel("<html>" + (index + 1) + ". " + escape(task.getName()) + "</html>");
		name.setForeground(tile.isCompleted() ? DONE.brighter() : Color.WHITE);
		JProgressBar bar = new JProgressBar(0, 100);
		bar.setValue(percent(tile, task));
		bar.setStringPainted(true);
		bar.setString(progressText(tile, task));
		bar.setForeground(tile.isCompleted() ? DONE : STARTED);
		bar.setPreferredSize(new Dimension(10, 14));
		row.add(name, BorderLayout.NORTH);
		row.add(bar, BorderLayout.SOUTH);
		row.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				tileMenu(index, tile).show(row, e.getX(), e.getY());
			}
		});
		return row;
	}

	private JPopupMenu tileMenu(int index, Tile tile)
	{
		JPopupMenu menu = new JPopupMenu();
		JMenuItem toggle = new JMenuItem(tile.isCompleted() ? "Mark not done" : "Mark done");
		toggle.addActionListener(e -> plugin.toggleComplete(index));
		JMenuItem change = new JMenuItem("Change task");
		change.addActionListener(e -> openPicker(index));
		JMenuItem clear = new JMenuItem("Clear square");
		clear.addActionListener(e -> plugin.clearTile(index));
		menu.add(toggle);
		menu.add(change);
		menu.add(clear);
		return menu;
	}

	private static int percent(Tile tile, BingoTask task)
	{
		return tile.isCompleted() ? 100 : (int) Math.min(99, tile.getProgress() * 100 / task.getAmount());
	}

	private static String progressText(Tile tile, BingoTask task)
	{
		if (tile.isCompleted())
		{
			return "Done";
		}
		if (task.getType() == TaskType.MANUAL)
		{
			return "Mark done by hand";
		}
		return NUM.format(tile.getProgress()) + " / " + NUM.format(task.getAmount());
	}

	// ---------- Picker view ----------

	private JPanel buildPickerView()
	{
		JPanel view = new JPanel(new BorderLayout(0, 6));
		view.setBorder(new EmptyBorder(8, 8, 8, 8));

		JPanel top = new JPanel(new GridLayout(0, 1, 0, 4));
		JButton back = new JButton("Back to board");
		back.addActionListener(e -> cards.show(root, BOARD_VIEW));
		pickerTitle.setForeground(Color.WHITE);
		search.setIcon(IconTextField.Icon.SEARCH);
		search.setPreferredSize(new Dimension(PANEL_WIDTH - 16, 30));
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
		top.add(back);
		top.add(pickerTitle);
		top.add(search);
		top.add(category);

		resultList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		resultList.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		resultList.setCellRenderer(new DefaultListCellRenderer()
		{
			@Override
			public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus)
			{
				BingoTask t = (BingoTask) value;
				String text = "<html><div style='width:150px'>" + escape(t.getName())
					+ "<br><font color='#9a9a9a'>" + t.getCategory() + " · " + typeLabel(t.getType()) + "</font></div></html>";
				JLabel l = (JLabel) super.getListCellRendererComponent(list, text, index, selected, focus);
				l.setBorder(new EmptyBorder(4, 4, 4, 4));
				return l;
			}
		});
		resultList.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				BingoTask t = resultList.getSelectedValue();
				if (t != null && pickingIndex >= 0)
				{
					plugin.setTask(pickingIndex, t.getId());
					cards.show(root, BOARD_VIEW);
				}
			}
		});
		JScrollPane scroll = new JScrollPane(resultList);
		scroll.getVerticalScrollBar().setUnitIncrement(16);

		view.add(top, BorderLayout.NORTH);
		view.add(scroll, BorderLayout.CENTER);
		return view;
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
		List<String> used = new ArrayList<>();
		if (board != null)
		{
			for (Tile t : board.getTiles())
			{
				used.add(t.getTaskId());
			}
		}
		results.clear();
		for (BingoTask t : library.search(search.getText(), ALL.equals(cat) ? null : cat))
		{
			if (!used.contains(t.getId()))
			{
				results.addElement(t);
			}
		}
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

	// ---------- Buttons ----------

	private void newBoard()
	{
		Integer[] sizes = {3, 4, 5, 6, 7};
		Object size = JOptionPane.showInputDialog(this, "Board size (squares per side):", "New board",
			JOptionPane.PLAIN_MESSAGE, null, sizes, 5);
		if (size == null)
		{
			return;
		}
		if (board != null && board.completedCount() > 0 && !confirm("This replaces your current board and its progress. Continue?"))
		{
			return;
		}
		String name = JOptionPane.showInputDialog(this, "Board name:", "Clan Bingo");
		plugin.newBoard(name == null || name.trim().isEmpty() ? "Clan Bingo" : name.trim(), (Integer) size);
	}

	private void randomFill()
	{
		List<String> options = new ArrayList<>();
		options.add(ALL);
		options.addAll(library.categories());
		Object choice = JOptionPane.showInputDialog(this, "Pick random tasks from:", "Random fill",
			JOptionPane.PLAIN_MESSAGE, null, options.toArray(), ALL);
		if (choice != null)
		{
			plugin.fillRandom(ALL.equals(choice) ? null : (String) choice);
		}
	}

	private void shareCode()
	{
		String code = plugin.exportCode();
		Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(code), null);
		JOptionPane.showMessageDialog(this, "Board code copied. Paste it in your clan Discord;\n"
			+ "clan members press Import code and paste it in.", "Share code", JOptionPane.INFORMATION_MESSAGE);
	}

	private void importCode()
	{
		String code = JOptionPane.showInputDialog(this, "Paste a board code:");
		if (code == null || code.trim().isEmpty())
		{
			return;
		}
		if (board != null && board.completedCount() > 0 && !confirm("This replaces your current board and its progress. Continue?"))
		{
			return;
		}
		try
		{
			plugin.importCode(code);
		}
		catch (IllegalArgumentException e)
		{
			JOptionPane.showMessageDialog(this, e.getMessage(), "Import code", JOptionPane.WARNING_MESSAGE);
		}
	}

	private boolean confirm(String message)
	{
		return JOptionPane.showConfirmDialog(this, message, "Clan Bingo", JOptionPane.YES_NO_OPTION)
			== JOptionPane.YES_OPTION;
	}

	private static String escape(String s)
	{
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
