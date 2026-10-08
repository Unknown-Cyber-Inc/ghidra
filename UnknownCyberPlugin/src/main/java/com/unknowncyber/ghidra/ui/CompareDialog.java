package com.unknowncyber.ghidra.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Highlighter;

import com.unknowncyber.ghidra.model.ProcedureCode;
import com.unknowncyber.ghidra.ui.Ui.Kind;

import docking.DialogComponentProvider;
import docking.DockingWindowManager;

/** Side-by-side procedure comparison with line-level diff highlighting and synchronised scrolling. */
public final class CompareDialog extends DialogComponentProvider {

	private final JTextArea left;
	private final JTextArea right;
	private final JScrollPane leftScroll;
	private final JScrollPane rightScroll;
	private final JCheckBox sync = new JCheckBox("Synchronise scrolling", true);
	private final JCheckBox highlight = new JCheckBox("Highlight differences", true);
	private final JLabel stats = Brand.hint("");
	private final Brand.Meter meter = new Brand.Meter();
	private boolean syncing;

	private CompareDialog(ProcedureCode a, ProcedureCode b) {
		super("Compare procedures", false, false, true, false);
		left = area(a.text());
		right = area(b.text());
		leftScroll = new JScrollPane(left);
		rightScroll = new JScrollPane(right);
		JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, pane("This procedure", a, leftScroll),
			pane("Similar procedure", b, rightScroll));
		split.setResizeWeight(0.5);

		JPanel top = new JPanel(new BorderLayout());
		top.setOpaque(false);
		JPanel toggles = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 2));
		toggles.setOpaque(false);
		Brand.checkbox(sync);
		Brand.checkbox(highlight);
		toggles.add(sync);
		toggles.add(highlight);
		top.add(toggles, BorderLayout.WEST);
		JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 2));
		right.setOpaque(false);
		right.add(stats);
		right.add(meter);
		top.add(right, BorderLayout.EAST);
		top.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));

		JPanel panel = new JPanel(new BorderLayout());
		if (Brand.isActive()) {
			panel.setBackground(Brand.INK);
			split.setOpaque(false);
			split.setBorder(null);
			split.setDividerSize(10);
			split.putClientProperty("FlatLaf.style", "background: #150A24; gripColor: #150A24");
		}
		panel.add(top, BorderLayout.NORTH);
		panel.add(split, BorderLayout.CENTER);
		panel.setPreferredSize(Ui.dim(1000, 620));
		addWorkPanel(panel);
		addDismissButton();
		setRememberSize(true);

		leftScroll.getVerticalScrollBar().addAdjustmentListener(e -> mirror(leftScroll, rightScroll));
		rightScroll.getVerticalScrollBar().addAdjustmentListener(e -> mirror(rightScroll, leftScroll));
		highlight.addActionListener(e -> applyHighlight());
		applyHighlight();
	}

	private static JTextArea area(String text) {
		JTextArea a = new JTextArea(text);
		a.setEditable(false);
		a.setLineWrap(false);
		a.setFont(Ui.monospace(a));
		if (Brand.isActive()) {
			a.setBackground(Brand.FIELD);
			a.setForeground(Brand.TEXT);
			a.setCaretColor(Brand.TEXT);
			a.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
		}
		return a;
	}

	private static JPanel pane(String title, ProcedureCode code, JScrollPane scroll) {
		JPanel p = new JPanel(new BorderLayout(0, 4));
		p.setBorder(BorderFactory.createEmptyBorder(4, 6, 6, 6));
		JPanel head = new JPanel();
		head.setLayout(new javax.swing.BoxLayout(head, javax.swing.BoxLayout.Y_AXIS));
		head.add(Ui.heading(title));
		head.add(Ui.muted((code.name().isBlank() ? "(unnamed)" : code.name()) + " @ " + code.startEa()));
		JLabel hash = Ui.muted("File " + Ui.shortHash(code.binaryId(), 20));
		hash.setToolTipText(code.binaryId());
		head.add(hash);
		p.add(head, BorderLayout.NORTH);
		p.add(scroll, BorderLayout.CENTER);
		return p;
	}

	private void mirror(JScrollPane source, JScrollPane target) {
		if (syncing || !sync.isSelected()) {
			return;
		}
		syncing = true;
		try {
			JScrollBar s = source.getVerticalScrollBar();
			JScrollBar t = target.getVerticalScrollBar();
			int span = s.getMaximum() - s.getVisibleAmount() - s.getMinimum();
			double ratio = span <= 0 ? 0 : (s.getValue() - s.getMinimum()) / (double) span;
			int tspan = t.getMaximum() - t.getVisibleAmount() - t.getMinimum();
			t.setValue((int) Math.round(t.getMinimum() + ratio * tspan));
		}
		finally {
			syncing = false;
		}
	}

	private void applyHighlight() {
		left.getHighlighter().removeAllHighlights();
		right.getHighlighter().removeAllHighlights();
		if (!highlight.isSelected()) {
			stats.setText("");
			meter.setVisible(false);
			return;
		}
		List<String> a = Arrays.asList(left.getText().split("\n", -1));
		List<String> b = Arrays.asList(right.getText().split("\n", -1));
		Diff diff = Diff.lines(a, b);
		paint(left, diff.leftChanged, Brand.withAlpha(Brand.status(Kind.ERROR), 0.20));
		paint(right, diff.rightChanged, Brand.withAlpha(Brand.status(Kind.SUCCESS), 0.20));
		int total = Math.max(1, Math.max(a.size(), b.size()));
		String muted = hex(Brand.mutedText());
		stats.setText("<html><span style='color:" + muted + "'>" + diff.same + " identical</span> · <span style='color:" +
			hex(Brand.status(Kind.ERROR)) + "'>" + diff.leftChanged.size() + " only here</span> · <span style='color:" +
			hex(Brand.status(Kind.SUCCESS)) + "'>" + diff.rightChanged.size() + " only there</span></html>");
		meter.setVisible(true);
		meter.setValue(diff.same / (double) total);
	}

	private static String hex(Color c) {
		return String.format("#%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
	}

	private static void paint(JTextArea area, List<Integer> lines, Color color) {
		Highlighter.HighlightPainter painter = new DefaultHighlighter.DefaultHighlightPainter(color);
		for (int line : lines) {
			try {
				int start = area.getLineStartOffset(line);
				int end = area.getLineEndOffset(line);
				area.getHighlighter().addHighlight(start, end, painter);
			}
			catch (BadLocationException ignored) {
				// line index out of range; nothing to paint
			}
		}
	}

	public static void show(Component parent, ProcedureCode a, ProcedureCode b) {
		DockingWindowManager.showDialog(parent, new CompareDialog(a, b));
	}

	/** Minimal LCS-based line diff. */
	static final class Diff {
		final List<Integer> leftChanged = new ArrayList<>();
		final List<Integer> rightChanged = new ArrayList<>();
		int same;

		static Diff lines(List<String> a, List<String> b) {
			int n = a.size();
			int m = b.size();
			int[][] lcs = new int[n + 1][m + 1];
			for (int i = n - 1; i >= 0; i--) {
				for (int j = m - 1; j >= 0; j--) {
					lcs[i][j] = a.get(i).equals(b.get(j)) ? lcs[i + 1][j + 1] + 1 : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
				}
			}
			Diff d = new Diff();
			int i = 0;
			int j = 0;
			while (i < n && j < m) {
				if (a.get(i).equals(b.get(j))) {
					d.same++;
					i++;
					j++;
				}
				else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
					d.leftChanged.add(i++);
				}
				else {
					d.rightChanged.add(j++);
				}
			}
			while (i < n) {
				d.leftChanged.add(i++);
			}
			while (j < m) {
				d.rightChanged.add(j++);
			}
			return d;
		}
	}
}
