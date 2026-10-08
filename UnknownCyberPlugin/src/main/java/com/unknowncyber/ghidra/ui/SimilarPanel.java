package com.unknowncyber.ghidra.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.ToDoubleFunction;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.ListCellRenderer;
import javax.swing.SwingConstants;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;

import com.unknowncyber.ghidra.model.SimilarProcedure;

/** Similar procedures grouped by containing file. */
public final class SimilarPanel extends JPanel {

	private static final long serialVersionUID = 1L;

	private final Async async = new Async();
	private final DefaultMutableTreeNode root = new DefaultMutableTreeNode("root");
	private final DefaultTreeModel model = new DefaultTreeModel(root);
	private final JTree tree = new JTree(model);
	private final JLabel count = Brand.hint("");
	private final JLabel empty = Brand.muted("No similar procedures above the similarity threshold.");
	private final JLabel busy = Brand.hint("");
	private final Banner banner = new Banner();
	private final JButton inspect = Brand.secondary("Inspect", null);
	private final JButton compare = Brand.primary("Compare");
	private final JButton jump = Brand.secondary("Go to", null);
	private final JButton refresh = Brand.secondary("⟳", "Reload");
	private IntConsumer countListener = n -> {
	};
	private Callable<List<SimilarProcedure>> loader;
	private String key = "";
	private String loadedKey;
	private String currentBinary = "";

	private Consumer<SimilarProcedure> onInspect = p -> {
	};
	private Consumer<SimilarProcedure> onCompare = p -> {
	};
	private Consumer<SimilarProcedure> onJump = p -> {
	};

	public SimilarPanel() {
		super(new BorderLayout(0, 6));
		setOpaque(false);
		JPanel head = new JPanel(new BorderLayout());
		head.setOpaque(false);
		JPanel titles = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
		titles.setOpaque(false);
		JLabel heading = Ui.heading("Similar procedures");
		if (Brand.isActive()) {
			heading.setForeground(Brand.TEXT);
		}
		titles.add(heading);
		titles.add(count);
		head.add(titles, BorderLayout.WEST);
		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		buttons.setOpaque(false);
		for (JButton b : new JButton[] { inspect, compare, jump, refresh }) {
			b.setFocusable(false);
			buttons.add(b);
		}
		head.add(buttons, BorderLayout.EAST);
		JPanel north = new JPanel(new BorderLayout());
		north.setOpaque(false);
		north.add(head, BorderLayout.NORTH);
		north.add(banner, BorderLayout.CENTER);
		north.add(busy, BorderLayout.SOUTH);
		add(north, BorderLayout.NORTH);

		tree.setRootVisible(false);
		tree.setShowsRootHandles(true);
		tree.setRowHeight(Brand.ROW_HEIGHT);
		tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
		tree.setCellRenderer(new Renderer());
		if (Brand.isActive()) {
			tree.setBackground(Brand.CARD);
			tree.setOpaque(false);
			tree.putClientProperty("FlatLaf.style", "background: #1D1030; selectionBackground: #55E0FA1F; selectionInactiveBackground: #55E0FA1F;" +
				" selectionForeground: #FFFFFF; selectionInactiveForeground: #FFFFFF; selectionBorderColor: #1D1030; icon.expandedColor: #9D93B0; icon.collapsedColor: #9D93B0");
		}
		tree.addTreeSelectionListener(e -> updateButtons());
		tree.addMouseListener(new MouseAdapter() {
			@Override
			public void mouseClicked(MouseEvent e) {
				if (e.getClickCount() == 2 && selected() != null) {
					onInspect.accept(selected());
				}
			}
		});
		JScrollPane scroll = new JScrollPane(tree);
		Brand.flat(scroll);
		add(scroll, BorderLayout.CENTER);
		empty.setHorizontalAlignment(SwingConstants.CENTER);
		empty.setVisible(false);
		add(empty, BorderLayout.SOUTH);

		inspect.addActionListener(e -> fire(onInspect));
		compare.addActionListener(e -> fire(onCompare));
		jump.addActionListener(e -> fire(onJump));
		refresh.addActionListener(e -> reload(true));
		busy.setVisible(false);
		updateButtons();
	}

	public void onInspect(Consumer<SimilarProcedure> h) {
		onInspect = h;
	}

	public void onCompare(Consumer<SimilarProcedure> h) {
		onCompare = h;
	}

	public void onJump(Consumer<SimilarProcedure> h) {
		onJump = h;
	}

	public void onCountChanged(IntConsumer h) {
		countListener = h;
	}

	public void setLoader(String newKey, String binaryId, Callable<List<SimilarProcedure>> newLoader) {
		async.invalidate();
		busy.setVisible(false);
		banner.clear();
		loader = newLoader;
		currentBinary = binaryId == null ? "" : binaryId;
		if (!newKey.equals(loadedKey)) {
			root.removeAllChildren();
			model.reload();
			count.setText("");
			empty.setVisible(false);
			loadedKey = null;
			countListener.accept(0);
		}
		key = newKey;
		setEnabled(newLoader != null);
		updateButtons();
	}

	public void reload(boolean force) {
		Callable<List<SimilarProcedure>> l = loader;
		if (l == null || (!force && key.equals(loadedKey))) {
			return;
		}
		async.invalidate();
		banner.clear();
		busy.setText("Loading similar procedures…");
		busy.setVisible(true);
		String k = key;
		async.run(l, items -> {
			if (loader != l) {
				return;
			}
			loadedKey = k;
			populate(items);
		}, e -> banner.error(e.getMessage()), () -> busy.setVisible(false));
	}

	public SimilarProcedure selected() {
		TreePath path = tree.getSelectionPath();
		if (path == null) {
			return null;
		}
		Object node = path.getLastPathComponent();
		if (node instanceof DefaultMutableTreeNode n && n.getUserObject() instanceof SimilarProcedure p) {
			return p;
		}
		return null;
	}

	private void populate(List<SimilarProcedure> procs) {
		root.removeAllChildren();
		Map<String, DefaultMutableTreeNode> groups = new LinkedHashMap<>();
		for (SimilarProcedure p : procs) {
			DefaultMutableTreeNode group = groups.computeIfAbsent(p.binaryId(), id -> {
				DefaultMutableTreeNode g = new DefaultMutableTreeNode(new FileGroup(id, id.equals(currentBinary)));
				root.add(g);
				return g;
			});
			group.add(new DefaultMutableTreeNode(p));
		}
		model.reload();
		for (int i = 0; i < root.getChildCount(); i++) {
			DefaultMutableTreeNode g = (DefaultMutableTreeNode) root.getChildAt(i);
			FileGroup fg = (FileGroup) g.getUserObject();
			if (fg.current() || root.getChildCount() <= 3) {
				tree.expandPath(new TreePath(g.getPath()));
			}
		}
		count.setText(procs.isEmpty() ? "" : "(" + procs.size() + " in " + groups.size() + " files)");
		empty.setVisible(procs.isEmpty());
		countListener.accept(procs.size());
		updateButtons();
	}

	private void updateButtons() {
		SimilarProcedure p = selected();
		inspect.setEnabled(p != null);
		compare.setEnabled(p != null);
		jump.setEnabled(p != null && p.binaryId().equals(currentBinary));
	}

	private void fire(Consumer<SimilarProcedure> handler) {
		SimilarProcedure p = selected();
		if (p != null) {
			handler.accept(p);
		}
	}

	record FileGroup(String binaryId, boolean current) {
	}

	private static final class Renderer extends DefaultTreeCellRenderer {
		private static final long serialVersionUID = 1L;

		Renderer() {
			if (Brand.isActive()) {
				setBackgroundNonSelectionColor(Brand.CARD);
				setBackgroundSelectionColor(Brand.withAlpha(Brand.CYAN, 0.12));
				setTextSelectionColor(Brand.TEXT_STRONG);
				setTextNonSelectionColor(Brand.TEXT);
				setBorderSelectionColor(Brand.CARD);
				setOpenIcon(null);
				setClosedIcon(null);
				setLeafIcon(null);
			}
		}

		@Override
		public Component getTreeCellRendererComponent(JTree t, Object value, boolean sel, boolean expanded, boolean leaf,
				int row, boolean hasFocus) {
			super.getTreeCellRendererComponent(t, value, sel, expanded, leaf, row, hasFocus);
			Object user = value instanceof DefaultMutableTreeNode n ? n.getUserObject() : value;
			if (user instanceof FileGroup g) {
				setText(g.current() ? "This file  (" + Ui.shortHash(g.binaryId(), 16) + ")" : Ui.shortHash(g.binaryId(), 24));
				setToolTipText(g.binaryId());
				setFont(getFont().deriveFont(java.awt.Font.BOLD, 12f));
				if (Brand.isActive()) {
					setForeground(Brand.TEXT);
				}
			}
			else if (user instanceof SimilarProcedure p) {
				setText(String.format("%-14s  %3d blk  %4d code", p.startEa(), p.blockCount(), p.codeCount()));
				setToolTipText(null);
				setFont(Ui.monospace(this));
				if (Brand.isActive()) {
					setForeground(sel ? Brand.TEXT_STRONG : Brand.TEXT_MUTED);
				}
			}
			return this;
		}
	}

	/**
	 * List row with a label, a similarity bar and the score (file matches): {@code label (stretch) · bar (70) · 0.97}.
	 */
	public static final class BarRowRenderer<T> extends JPanel implements ListCellRenderer<T> {
		private static final long serialVersionUID = 1L;
		private final Function<T, String> labelOf;
		private final ToDoubleFunction<T> scoreOf;
		private final Function<T, String> tooltipOf;
		private final JLabel label = new JLabel();
		private final JLabel score = new JLabel();
		private final Brand.BarRenderer bar = new Brand.BarRenderer(v -> (Double) v, Brand.isActive() ? Brand.PINK : Ui.accent(Ui.Kind.INFO));
		private boolean selected;

		public BarRowRenderer(Function<T, String> labelOf, ToDoubleFunction<T> scoreOf, Function<T, String> tooltipOf) {
			super(new BorderLayout(8, 0));
			this.labelOf = labelOf;
			this.scoreOf = scoreOf;
			this.tooltipOf = tooltipOf;
			setOpaque(false);
			setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 4));
			score.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 12));
			score.setHorizontalAlignment(SwingConstants.RIGHT);
			score.setPreferredSize(new java.awt.Dimension(38, Brand.ROW_HEIGHT));
			bar.setPreferredSize(new java.awt.Dimension(78, Brand.ROW_HEIGHT));
			JPanel right = new JPanel(new BorderLayout(8, 0));
			right.setOpaque(false);
			right.add(bar, BorderLayout.CENTER);
			right.add(score, BorderLayout.EAST);
			add(label, BorderLayout.CENTER);
			add(right, BorderLayout.EAST);
		}

		@Override
		public Component getListCellRendererComponent(JList<? extends T> list, T value, int index, boolean isSelected,
				boolean cellHasFocus) {
			selected = isSelected;
			double s = scoreOf.applyAsDouble(value);
			label.setText(labelOf.apply(value));
			setToolTipText(tooltipOf.apply(value));
			score.setText(String.format("%.2f", s));
			bar.getTableCellRendererComponent(null, Double.valueOf(s), isSelected, false, index, 0);
			if (Brand.isActive()) {
				label.setForeground(isSelected ? Brand.TEXT_STRONG : Brand.TEXT);
				score.setForeground(Brand.TEXT_MUTED);
			}
			else {
				label.setForeground(isSelected ? list.getSelectionForeground() : list.getForeground());
				score.setForeground(Ui.accent(Ui.Kind.MUTED));
			}
			return this;
		}

		@Override
		protected void paintComponent(java.awt.Graphics g) {
			if (selected && Brand.isActive()) {
				g.setColor(Brand.withAlpha(Brand.CYAN, 0.12));
				g.fillRect(0, 0, getWidth(), getHeight());
				g.setColor(Brand.CYAN);
				g.fillRect(0, 0, 2, getHeight());
			}
			super.paintComponent(g);
		}
	}
}
