package com.unknowncyber.ghidra.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.table.TableColumn;
import javax.swing.table.TableColumnModel;

import com.unknowncyber.ghidra.model.ProcedureRow;

import docking.widgets.table.AbstractSortedTableModel;
import docking.widgets.table.GTable;
import docking.widgets.table.GTableFilterPanel;

/**
 * Stats strip, filter row and the procedure table (design 1b); filterable, sortable (context menu),
 * synchronised with the listing cursor.
 */
public final class ProceduresPanel extends JPanel {

	private static final long serialVersionUID = 1L;
	private static final String[] COLUMNS = { "Address", "Name", "", "Occurrences", "Blocks", "Code", "Type", "Notes", "Tags" };
	static final int COL_ADDRESS = 0, COL_NAME = 1, COL_BAR = 2, COL_OCC = 3, COL_BLOCKS = 4, COL_CODE = 5, COL_TYPE = 6,
			COL_NOTES = 7, COL_TAGS = 8;

	/** Table model; rows are immutable records so sorting never corrupts state. */
	static final class Model extends AbstractSortedTableModel<ProcedureRow> {
		private final List<ProcedureRow> rows = new ArrayList<>();
		long maxOccurrence;

		@Override
		public String getName() {
			return "Unknown Cyber procedures";
		}

		@Override
		public List<ProcedureRow> getModelData() {
			return rows;
		}

		void setRows(List<ProcedureRow> newRows) {
			rows.clear();
			rows.addAll(newRows);
			maxOccurrence = rows.stream().mapToLong(ProcedureRow::occurrenceCount).max().orElse(0);
			fireTableDataChanged();
		}

		void replace(ProcedureRow updated) {
			for (int i = 0; i < rows.size(); i++) {
				if (rows.get(i).startEa().equals(updated.startEa())) {
					rows.set(i, updated);
					fireTableRowsUpdated(i, i);
					return;
				}
			}
		}

		@Override
		public int getColumnCount() {
			return COLUMNS.length;
		}

		@Override
		public String getColumnName(int column) {
			return COLUMNS[column];
		}

		@Override
		public boolean isSortable(int columnIndex) {
			return true;
		}

		@Override
		public Class<?> getColumnClass(int columnIndex) {
			return switch (columnIndex) {
				case COL_ADDRESS -> AddressValue.class;
				case COL_BAR -> Double.class;
				case COL_OCC -> OccurrenceValue.class;
				case COL_BLOCKS, COL_CODE, COL_NOTES, COL_TAGS -> Integer.class;
				default -> String.class;
			};
		}

		@Override
		public Object getColumnValueForRow(ProcedureRow t, int columnIndex) {
			return switch (columnIndex) {
				case COL_ADDRESS -> new AddressValue(t.startEa(), t.rva());
				case COL_NAME -> t.name();
				case COL_BAR -> Brand.occurrenceRatio(t.occurrenceCount(), maxOccurrence);
				case COL_OCC -> new OccurrenceValue(t.occurrenceCount());
				case COL_BLOCKS -> t.blockCount();
				case COL_CODE -> t.codeCount();
				case COL_TYPE -> t.status();
				case COL_NOTES -> t.noteCount();
				case COL_TAGS -> t.tagCount();
				default -> "";
			};
		}
	}

	/** Occurrence count: renders with a thousands separator, sorts numerically. */
	public record OccurrenceValue(long value) implements Comparable<OccurrenceValue> {
		@Override
		public int compareTo(OccurrenceValue o) {
			return Long.compare(value, o.value);
		}

		@Override
		public String toString() {
			return String.format("%,d", value);
		}
	}

	/** Three tiles: procedures · with matches · annotated. */
	public static final class StatsStrip extends JPanel {
		private static final long serialVersionUID = 1L;
		final Brand.StatTile procedures = new Brand.StatTile("procedures", Brand.TEXT_STRONG);
		final Brand.StatTile matches = new Brand.StatTile("with matches", Brand.CYAN);
		final Brand.StatTile annotated = new Brand.StatTile("annotated", Brand.PINK);

		StatsStrip() {
			super(new GridLayout(1, 3, 8, 0));
			setOpaque(false);
			add(procedures);
			add(matches);
			add(annotated);
		}

		void setCounts(List<ProcedureRow> rows) {
			if (rows == null || rows.isEmpty()) {
				procedures.setValue("–");
				matches.setValue("–");
				annotated.setValue("–");
				return;
			}
			procedures.setValue(String.format("%,d", rows.size()));
			matches.setValue(String.format("%,d", rows.stream().filter(r -> r.occurrenceCount() > 1).count()));
			annotated.setValue(String.format("%,d", rows.stream().filter(r -> r.noteCount() > 0 || r.tagCount() > 0).count()));
		}

		public String value(String key) {
			return switch (key) {
				case "procedures" -> procedures.value();
				case "matches" -> matches.value();
				default -> annotated.value();
			};
		}
	}

	/** Address cell value: renders as hex text, sorts numerically. */
	public record AddressValue(String text, long value) implements Comparable<AddressValue> {
		@Override
		public int compareTo(AddressValue o) {
			return Long.compareUnsigned(value, o.value);
		}

		@Override
		public String toString() {
			return text;
		}
	}

	private final Model model = new Model();
	private final GTable table = new GTable(model);
	private final GTableFilterPanel<ProcedureRow> filter;
	public final StatsStrip stats = new StatsStrip();
	private final JButton load = Brand.secondary("Load procedures", null);
	private final JCheckBox follow = new JCheckBox("Follow cursor", true);
	private final JLabel count = Brand.hint("");
	private final JLabel empty = Brand.muted("No procedures loaded. Select an analysis version and click 'Load procedures'.");
	private final Banner banner = new Banner();
	private final JScrollPane scroll;
	private long imageBase;
	private boolean suppressSelection;
	private int sortColumn = COL_ADDRESS;
	private boolean sortAscending = true;

	private Consumer<ProcedureRow> onSelected = r -> {
	};
	private Consumer<ProcedureRow> onJump = r -> {
	};
	private Consumer<ProcedureRow> onRename = r -> {
	};
	private Runnable onLoad = () -> {
	};

	public ProceduresPanel() {
		super(new BorderLayout(0, 10));
		setOpaque(false);
		filter = new GTableFilterPanel<>(table, model);
		filter.setOpaque(false);
		filter.setBorder(BorderFactory.createEmptyBorder());
		styleFilter(filter);
		table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		table.setActionsEnabled(true);
		table.setAutoLookupColumn(COL_NAME);
		table.setAutoCreateColumnsFromModel(false);
		table.getTableHeader().setVisible(false);
		table.getTableHeader().setPreferredSize(new java.awt.Dimension(0, 0));
		Brand.table(table);
		TableColumnModel columns = table.getColumnModel();
		for (int col : new int[] { COL_TAGS, COL_NOTES, COL_TYPE, COL_CODE, COL_BLOCKS }) {
			TableColumn hidden = columns.getColumn(col);
			columns.removeColumn(hidden);
		}
		TableColumn address = columns.getColumn(0);
		address.setPreferredWidth(94);
		address.setMaxWidth(120);
		address.setCellRenderer(new Brand.RowRenderer(true, true, new Font(Font.MONOSPACED, Font.PLAIN, 12)));
		TableColumn name = columns.getColumn(1);
		name.setPreferredWidth(240);
		name.setCellRenderer(new Brand.RowRenderer(false, false, null));
		TableColumn bar = columns.getColumn(2);
		bar.setPreferredWidth(98);
		bar.setMaxWidth(120);
		bar.setCellRenderer(new Brand.BarRenderer(v -> v instanceof Double d ? d : 0.0, Brand.isActive() ? Brand.CYAN : Ui.accent(Ui.Kind.INFO)));
		TableColumn occ = columns.getColumn(3);
		occ.setPreferredWidth(56);
		occ.setMaxWidth(80);
		Brand.RowRenderer occRenderer = new Brand.RowRenderer(true, false, null);
		occRenderer.setHorizontalAlignment(SwingConstants.RIGHT);
		occ.setCellRenderer(occRenderer);
		table.getSelectionModel().addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting() && !suppressSelection) {
				onSelected.accept(selected());
			}
		});
		table.addMouseListener(new MouseAdapter() {
			@Override
			public void mouseClicked(MouseEvent e) {
				if (e.getClickCount() == 2 && selected() != null) {
					onJump.accept(selected());
				}
			}

			@Override
			public void mousePressed(MouseEvent e) {
				maybePopup(e);
			}

			@Override
			public void mouseReleased(MouseEvent e) {
				maybePopup(e);
			}
		});

		JPanel toolbar = new JPanel(new BorderLayout(8, 0));
		toolbar.setOpaque(false);
		toolbar.add(filter, BorderLayout.CENTER);
		JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
		right.setOpaque(false);
		follow.setToolTipText("Select the procedure under the listing cursor automatically");
		Brand.checkbox(follow);
		follow.addItemListener(e -> updateFollowText());
		updateFollowText();
		right.add(count);
		right.add(follow);
		right.add(load);
		toolbar.add(right, BorderLayout.EAST);
		load.addActionListener(e -> onLoad.run());

		JPanel north = new JPanel();
		north.setLayout(new BoxLayout(north, BoxLayout.Y_AXIS));
		north.setOpaque(false);
		stats.setAlignmentX(LEFT_ALIGNMENT);
		toolbar.setAlignmentX(LEFT_ALIGNMENT);
		banner.setAlignmentX(LEFT_ALIGNMENT);
		north.add(stats);
		north.add(Box.createVerticalStrut(10));
		north.add(toolbar);
		north.add(banner);
		add(north, BorderLayout.NORTH);

		scroll = new JScrollPane(table);
		Brand.flat(scroll);
		if (Brand.isActive()) {
			scroll.getViewport().setBackground(Brand.INK);
			table.setBackground(Brand.INK);
		}
		empty.setHorizontalAlignment(SwingConstants.CENTER);
		add(scroll, BorderLayout.CENTER);
		add(empty, BorderLayout.SOUTH);
		setProcedures(List.of());
	}

	/** Give Ghidra's filter panel the 1b field look (text field, label); leaves its option buttons alone. */
	private static void styleFilter(java.awt.Container c) {
		for (java.awt.Component child : c.getComponents()) {
			if (child instanceof javax.swing.JTextField tf) {
				Brand.field(tf);
				if (Brand.isActive()) {
					tf.setOpaque(true);
					tf.setBackground(Brand.FIELD);
					tf.setForeground(Brand.TEXT);
					tf.setCaretColor(Brand.TEXT);
					tf.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Brand.CARD_BORDER),
						BorderFactory.createEmptyBorder(4, 8, 4, 8)));
				}
			}
			else if (child instanceof JLabel l && Brand.isActive()) {
				l.setForeground(Brand.TEXT_MUTED);
			}
			else if (child instanceof JPanel p) {
				p.setOpaque(false);
			}
			if (child instanceof java.awt.Container inner) {
				styleFilter(inner);
			}
		}
	}

	private void updateFollowText() {
		if (Brand.isActive()) {
			follow.setText(follow.isSelected() ? "◉ Following cursor" : "○ Follow cursor");
			follow.setForeground(follow.isSelected() ? Brand.CYAN : Brand.TEXT_MUTED);
			follow.setIcon(new javax.swing.ImageIcon(new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB)));
			follow.setIconTextGap(0);
		}
	}

	// ---------------------------------------------------------------- wiring

	public void onSelected(Consumer<ProcedureRow> handler) {
		onSelected = handler;
	}

	public void onJump(Consumer<ProcedureRow> handler) {
		onJump = handler;
	}

	public void onRename(Consumer<ProcedureRow> handler) {
		onRename = handler;
	}

	public void onLoad(Runnable handler) {
		onLoad = handler;
	}

	public Banner banner() {
		return banner;
	}

	// ---------------------------------------------------------------- state

	public void setImageBase(long imageBase) {
		this.imageBase = imageBase;
	}

	public void setLoading(boolean loading) {
		load.setEnabled(!loading);
		load.setText(loading ? "Loading…" : (model.getRowCount() > 0 ? "Reload" : "Load procedures"));
	}

	public void setProcedures(List<ProcedureRow> rows) {
		model.setRows(rows);
		stats.setCounts(rows);
		boolean any = !rows.isEmpty();
		scroll.setVisible(any);
		empty.setVisible(!any);
		load.setText(any ? "Reload" : "Load procedures");
		count.setText("");
		applySort();
		revalidate();
		repaint();
		onSelected.accept(null);
	}

	/** Context-menu sorting replaces header clicks (the header is hidden). */
	public void sortBy(int column, boolean ascending) {
		sortColumn = column;
		sortAscending = ascending;
		applySort();
	}

	private void applySort() {
		docking.widgets.table.TableSortState state = docking.widgets.table.TableSortState.createDefaultSortState(sortColumn, sortAscending);
		model.setTableSortState(state);
	}

	public void clear() {
		setProcedures(List.of());
		banner.clear();
	}

	public List<ProcedureRow> procedures() {
		return new ArrayList<>(model.getModelData());
	}

	public void update(ProcedureRow row) {
		model.replace(row);
	}

	public ProcedureRow selected() {
		int viewRow = table.getSelectedRow();
		if (viewRow < 0) {
			return null;
		}
		return filter.getRowObject(viewRow);
	}

	/** Select the row whose RVA matches; returns false when absent or filtered out. */
	public boolean selectRva(long rva, boolean fromCursor) {
		for (ProcedureRow row : model.getModelData()) {
			if (row.rva() == rva) {
				int viewRow = filter.getViewRow(row);
				if (viewRow < 0) {
					return false;
				}
				suppressSelection = fromCursor;
				try {
					table.selectRow(viewRow);
					table.scrollToSelectedRow();
				}
				finally {
					suppressSelection = false;
				}
				if (fromCursor) {
					onSelected.accept(row);
				}
				return true;
			}
		}
		return false;
	}

	/** Called with the entry point of the function under the cursor (or null). */
	public void onCursorFunction(Long functionEntry) {
		if (!follow.isSelected() || functionEntry == null || !scroll.isVisible()) {
			return;
		}
		ProcedureRow current = selected();
		for (long candidate : new long[] { functionEntry - imageBase, functionEntry }) {
			if (candidate < 0) {
				continue;
			}
			if (current != null && current.rva() == candidate) {
				return;
			}
			if (selectRva(candidate, true)) {
				return;
			}
		}
	}

	public void focusFilter() {
		filter.requestFocusInWindow();
	}

	public void dispose() {
		filter.dispose();
	}

	// ---------------------------------------------------------------- context menu

	private void maybePopup(MouseEvent e) {
		if (!e.isPopupTrigger()) {
			return;
		}
		int viewRow = table.rowAtPoint(e.getPoint());
		if (viewRow >= 0) {
			table.setRowSelectionInterval(viewRow, viewRow);
		}
		ProcedureRow row = selected();
		JPopupMenu menu = new JPopupMenu();
		if (row != null) {
			JMenuItem jump = new JMenuItem("Go to in listing");
			jump.addActionListener(a -> onJump.accept(row));
			menu.add(jump);
			JMenuItem rename = new JMenuItem("Rename on server…");
			rename.addActionListener(a -> onRename.accept(row));
			menu.add(rename);
			menu.addSeparator();
			JMenuItem copyAddr = new JMenuItem("Copy address");
			copyAddr.addActionListener(a -> Ui.copyToClipboard(row.startEa()));
			menu.add(copyAddr);
			if (!row.hardHash().isBlank()) {
				JMenuItem copyHash = new JMenuItem("Copy group hash");
				copyHash.addActionListener(a -> Ui.copyToClipboard(row.hardHash()));
				menu.add(copyHash);
			}
			menu.addSeparator();
		}
		JMenu sort = new JMenu("Sort by");
		for (Object[] option : new Object[][] { { "Address", COL_ADDRESS, true }, { "Name", COL_NAME, true },
			{ "Occurrences", COL_OCC, false } }) {
			javax.swing.JCheckBoxMenuItem item = new javax.swing.JCheckBoxMenuItem((String) option[0], sortColumn == (int) option[1]);
			item.addActionListener(a -> sortBy((int) option[1], (boolean) option[2]));
			sort.add(item);
		}
		menu.add(sort);
		menu.show(e.getComponent(), e.getX(), e.getY());
	}
}
