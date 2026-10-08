package com.unknowncyber.ghidra.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.net.URL;
import java.util.function.ToDoubleFunction;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;

/**
 * Unknown Cyber brand layer for the dock panel (design 1b, "Cards").
 *
 * <p>Tokens, custom-painted surfaces (cards, pills, chips, bars) and FlatLaf per-component styles for the
 * stock widgets. The ink look is applied only on dark Ghidra themes ({@link #isActive()}); light themes keep
 * the plain, theme-derived look so nothing clashes with the rest of the tool.
 */
public final class Brand {

	// ---------------------------------------------------------------- tokens
	public static final Color INK = new Color(0x15, 0x0A, 0x24);
	public static final Color CARD = new Color(0x1D, 0x10, 0x30);
	public static final Color CARD_BORDER = new Color(0x2F, 0x1F, 0x48);
	public static final Color FIELD = new Color(0x0F, 0x06, 0x19);
	public static final Color CHIP_BORDER = new Color(0x3A, 0x2A, 0x55);
	public static final Color TRACK = new Color(0x2A, 0x1C, 0x3E);

	public static final Color TEXT = new Color(0xE4, 0xE0, 0xEC);
	public static final Color TEXT_STRONG = Color.WHITE;
	public static final Color TEXT_MUTED = new Color(0x9D, 0x93, 0xB0);
	public static final Color TEXT_PLACEHOLDER = new Color(0x6F, 0x65, 0x85);
	public static final Color CHIP_TEXT = new Color(0xB9, 0xB0, 0xC9);

	public static final Color PRIMARY = new Color(0x32, 0x9D, 0xB6);
	public static final Color ON_PRIMARY = new Color(0x06, 0x14, 0x1A);
	public static final Color CYAN = new Color(0x55, 0xE0, 0xFA);
	public static final Color MAGENTA = new Color(0xA9, 0x36, 0xB3);
	public static final Color PINK = new Color(0xE6, 0x88, 0xFF);
	public static final Color TAG_TEXT = new Color(0xF0, 0xB8, 0xFF);

	public static final Color SUCCESS = new Color(0x5F, 0xD3, 0x8A);
	public static final Color WARNING = new Color(0xFF, 0xB8, 0x4D);
	public static final Color ERROR = new Color(0xFF, 0x7B, 0x7B);
	public static final Color INFO = new Color(0x7A, 0xA6, 0xFF);

	public static final int RADIUS = 8; // arc diameter for 4 px corners
	public static final int RADIUS_CARD = 12;
	public static final int ROW_HEIGHT = 25;

	private static Boolean forced;

	private Brand() {
	}

	// ---------------------------------------------------------------- activation

	private static String appearance;

	/** The configured appearance (cached; {@link #refresh()} re-reads it). */
	public static String appearance() {
		if (appearance == null) {
			try {
				appearance = com.unknowncyber.ghidra.config.PluginSettings.load().getAppearance();
			}
			catch (RuntimeException e) {
				appearance = "brand";
			}
		}
		return appearance;
	}

	/** Forget the cached appearance (after the settings dialog saved). */
	public static void refresh() {
		appearance = null;
	}

	/**
	 * Whether the ink/cards look is in effect: {@link #force} (tests) → {@code -Dunknowncyber.brand=true|false} →
	 * the <i>Appearance</i> setting ({@code brand} = always, the default; {@code auto} = dark themes only;
	 * {@code plain} = never).
	 */
	public static boolean isActive() {
		if (forced != null) {
			return forced;
		}
		String prop = System.getProperty("unknowncyber.brand");
		if ("true".equalsIgnoreCase(prop) || "false".equalsIgnoreCase(prop)) {
			return Boolean.parseBoolean(prop);
		}
		return switch (appearance()) {
			case "plain" -> false;
			case "auto" -> Ui.isDark();
			default -> true;
		};
	}

	/** Test hook. */
	public static void force(Boolean active) {
		forced = active;
	}

	public static Color status(Ui.Kind kind) {
		if (!isActive()) {
			return Ui.accent(kind);
		}
		return switch (kind) {
			case SUCCESS -> SUCCESS;
			case WARNING -> WARNING;
			case ERROR -> ERROR;
			case INFO -> INFO;
			default -> TEXT_MUTED;
		};
	}

	public static Color withAlpha(Color c, double alpha) {
		return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) Math.round(alpha * 255));
	}

	public static Color mutedText() {
		return isActive() ? TEXT_MUTED : Ui.accent(Ui.Kind.MUTED);
	}

	public static Color text() {
		return isActive() ? TEXT : UIManager.getColor("Label.foreground");
	}

	private static String hex(Color c) {
		return String.format("#%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
	}

	private static String hexa(Color c, double alpha) {
		return String.format("#%02X%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue(), (int) Math.round(alpha * 255));
	}

	private static void style(JComponent c, String flatLafStyle) {
		if (isActive()) {
			// FlatLaf per-component styling (Ghidra themes are FlatLaf based); ignored by other LaFs.
			c.putClientProperty("FlatLaf.style", flatLafStyle);
		}
	}

	// ---------------------------------------------------------------- surfaces

	/** Rounded card surface; a plain etched panel on light themes. */
	public static class Card extends JPanel {
		private static final long serialVersionUID = 1L;
		private final Color fill;
		private final Color border;

		public Card() {
			this(CARD, CARD_BORDER);
		}

		public Card(Color fill, Color border) {
			super(new java.awt.BorderLayout(0, 10));
			this.fill = fill;
			this.border = border;
			setOpaque(false);
			setBorder(isActive() ? BorderFactory.createEmptyBorder(10, 10, 10, 10)
					: BorderFactory.createCompoundBorder(BorderFactory.createEtchedBorder(),
						BorderFactory.createEmptyBorder(8, 8, 8, 8)));
		}

		@Override
		protected void paintComponent(Graphics g) {
			if (isActive()) {
				Graphics2D g2 = (Graphics2D) g.create();
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				g2.setColor(fill);
				g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, RADIUS_CARD, RADIUS_CARD);
				if (border != null) {
					g2.setColor(border);
					g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, RADIUS_CARD, RADIUS_CARD);
				}
				g2.dispose();
			}
			super.paintComponent(g);
		}
	}

	/** Three-tile stats strip entry: big number + caption. */
	public static final class StatTile extends Card {
		private static final long serialVersionUID = 1L;
		private final JLabel number = new JLabel("–");

		public StatTile(String caption, Color numberColor) {
			super(CARD, null);
			setLayout(new java.awt.BorderLayout(0, 2));
			setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
			number.setFont(number.getFont().deriveFont(Font.BOLD, 18f));
			number.setForeground(isActive() ? numberColor : UIManager.getColor("Label.foreground"));
			JLabel label = muted(caption);
			add(number, java.awt.BorderLayout.NORTH);
			add(label, java.awt.BorderLayout.SOUTH);
		}

		public void setValue(String text) {
			number.setText(text);
		}

		public String value() {
			return number.getText();
		}
	}

	/** Status pill: "● Ready" with the kind colour at 14 % behind it. */
	public static final class Pill extends JLabel {
		private static final long serialVersionUID = 1L;
		private Ui.Kind kind = Ui.Kind.MUTED;

		public Pill(String text, Ui.Kind kind) {
			setOpaque(false);
			setBorder(BorderFactory.createEmptyBorder(2, 9, 2, 9));
			setFont(getFont().deriveFont(Font.PLAIN, 11f));
			set(text, kind);
		}

		public void set(String text, Ui.Kind newKind) {
			kind = newKind;
			setText((isActive() ? "● " : "") + text);
			setForeground(status(kind));
			repaint();
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			Color c = status(kind);
			int h = getHeight();
			g2.setColor(withAlpha(c, isActive() ? 0.14 : 0.16));
			g2.fillRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
			if (!isActive()) {
				g2.setColor(withAlpha(c, 0.47));
				g2.drawRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
			}
			g2.dispose();
			super.paintComponent(g);
		}
	}

	/** Tag chip (magenta 25 %, pink text) or pipeline-stage chip (status colour). */
	public static final class Chip extends JLabel {
		private static final long serialVersionUID = 1L;
		private final Color color;
		private final boolean outlined;

		public static Chip tag(String text) {
			return new Chip(text, isActive() ? MAGENTA : Ui.accent(Ui.Kind.INFO), isActive() ? TAG_TEXT : Ui.accent(Ui.Kind.INFO), false);
		}

		public static Chip stage(String text, Ui.Kind kind) {
			return new Chip(text, status(kind), status(kind), true);
		}

		private Chip(String text, Color color, Color fg, boolean outlined) {
			super(text);
			this.color = color;
			this.outlined = outlined;
			setOpaque(false);
			setForeground(fg);
			setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
			setFont(getFont().deriveFont(Font.PLAIN, 11f));
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			int h = getHeight();
			g2.setColor(withAlpha(color, outlined ? 0.14 : 0.25));
			g2.fillRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
			if (outlined) {
				g2.setColor(withAlpha(color, 0.45));
				g2.drawRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
			}
			g2.dispose();
			super.paintComponent(g);
		}
	}

	/** Dashed "+ tag" chip. */
	public static JButton addTagChip() {
		JButton b = new JButton("+ tag") {
			private static final long serialVersionUID = 1L;

			@Override
			protected void paintComponent(Graphics g) {
				if (!isActive()) {
					super.paintComponent(g);
					return;
				}
				Graphics2D g2 = (Graphics2D) g.create();
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				boolean hover = getModel().isRollover();
				g2.setColor(hover ? PINK : CHIP_BORDER);
				g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 0, new float[] { 3f, 2f }, 0));
				int h = getHeight();
				g2.drawRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
				g2.setColor(hover ? TAG_TEXT : TEXT_MUTED);
				g2.setFont(getFont());
				java.awt.FontMetrics fm = g2.getFontMetrics();
				g2.drawString(getText(), (getWidth() - fm.stringWidth(getText())) / 2, (h + fm.getAscent() - fm.getDescent()) / 2);
				g2.dispose();
			}
		};
		b.setFocusable(false);
		b.setContentAreaFilled(false);
		b.setBorderPainted(!isActive());
		b.setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
		b.setFont(b.getFont().deriveFont(Font.PLAIN, 11f));
		b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
		b.setToolTipText("Add a tag");
		return b;
	}

	/** Checkable version chip (rounded 12 px). */
	public static final class VersionChip extends JToggleButton {
		private static final long serialVersionUID = 1L;

		public VersionChip(String text) {
			super(text);
			setFocusable(false);
			setFont(getFont().deriveFont(Font.PLAIN, 11f));
			setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
			if (isActive()) {
				setContentAreaFilled(false);
				setBorderPainted(false);
				setBorder(BorderFactory.createEmptyBorder(3, 9, 3, 9));
			}
			else {
				setMargin(new Insets(2, 8, 2, 8));
			}
		}

		@Override
		protected void paintComponent(Graphics g) {
			if (!isActive()) {
				super.paintComponent(g);
				return;
			}
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			int h = getHeight();
			boolean on = isSelected();
			if (on) {
				g2.setColor(PRIMARY);
				g2.fillRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
			}
			g2.setColor(on ? PRIMARY : getModel().isRollover() ? PRIMARY : CHIP_BORDER);
			g2.drawRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
			g2.setColor(on ? ON_PRIMARY : getModel().isRollover() ? TEXT_STRONG : CHIP_TEXT);
			g2.setFont(on ? getFont().deriveFont(Font.BOLD) : getFont());
			java.awt.FontMetrics fm = g2.getFontMetrics();
			g2.drawString(getText(), (getWidth() - fm.stringWidth(getText())) / 2, (h + fm.getAscent() - fm.getDescent()) / 2);
			g2.dispose();
		}
	}

	// ---------------------------------------------------------------- buttons

	/** Gradient primary button (Upload…, Compare, Save, Open settings). */
	public static JButton primary(String text) {
		JButton b = new JButton(text) {
			private static final long serialVersionUID = 1L;

			@Override
			protected void paintComponent(Graphics g) {
				if (!isActive()) {
					super.paintComponent(g);
					return;
				}
				Graphics2D g2 = (Graphics2D) g.create();
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				boolean hover = getModel().isRollover() && isEnabled();
				Color a = hover ? CYAN : PRIMARY;
				Color z = hover ? PINK : MAGENTA;
				if (!isEnabled()) {
					a = withAlpha(PRIMARY, 0.35);
					z = withAlpha(MAGENTA, 0.35);
				}
				g2.setPaint(new GradientPaint(0, 0, a, getWidth(), 0, z));
				g2.fillRoundRect(0, 0, getWidth(), getHeight(), RADIUS, RADIUS);
				g2.setColor(!isEnabled() ? withAlpha(TEXT_STRONG, 0.5) : hover ? ON_PRIMARY : TEXT_STRONG);
				g2.setFont(getFont().deriveFont(Font.BOLD));
				java.awt.FontMetrics fm = g2.getFontMetrics();
				g2.drawString(getText(), (getWidth() - fm.stringWidth(getText())) / 2,
					(getHeight() + fm.getAscent() - fm.getDescent()) / 2);
				g2.dispose();
			}
		};
		b.setFocusable(false);
		if (isActive()) {
			b.setContentAreaFilled(false);
			b.setBorderPainted(false);
			b.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
			b.setForeground(TEXT_STRONG);
		}
		b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
		return b;
	}

	/** Outlined secondary button. */
	public static JButton secondary(String text, String tooltip) {
		JButton b = new JButton(text);
		b.setToolTipText(tooltip);
		b.setFocusable(false);
		b.setMargin(new Insets(4, 10, 4, 10));
		style(b, "background: " + hex(CARD) + "; borderColor: " + hex(CHIP_BORDER) + "; hoverBorderColor: " + hex(PRIMARY) +
			"; foreground: " + hex(TEXT) + "; hoverBackground: " + hex(CARD) + "; pressedBackground: " +
			hexa(PRIMARY, 0.18) + "; disabledText: " + hex(TEXT_PLACEHOLDER) + "; disabledBorderColor: " +
			hex(CARD_BORDER) + "; arc: " + RADIUS + "; focusWidth: 0; borderWidth: 1");
		return b;
	}

	/** Outlined with the brand colour (Test connection). */
	public static JButton outline(String text) {
		JButton b = secondary(text, null);
		style(b, "background: " + hex(INK) + "; borderColor: " + hex(PRIMARY) + "; hoverBorderColor: " + hex(CYAN) +
			"; foreground: " + hex(CYAN) + "; hoverBackground: " + hex(INK) + "; arc: " + RADIUS + "; focusWidth: 0");
		return b;
	}

	/** Text-only link button (Jump, Rename, ← Back). */
	public static JButton link(String text) {
		JButton b = new JButton(text);
		b.setFocusable(false);
		b.setContentAreaFilled(false);
		b.setBorderPainted(false);
		b.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
		b.setForeground(isActive() ? CYAN : Ui.accent(Ui.Kind.INFO));
		b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
		b.addMouseListener(new MouseAdapter() {
			@Override
			public void mouseEntered(MouseEvent e) {
				b.setForeground(isActive() ? PINK : Ui.accent(Ui.Kind.INFO).darker());
			}

			@Override
			public void mouseExited(MouseEvent e) {
				b.setForeground(isActive() ? CYAN : Ui.accent(Ui.Kind.INFO));
			}
		});
		return b;
	}

	// ---------------------------------------------------------------- labels / inputs

	public static JLabel muted(String text) {
		JLabel l = new JLabel(text);
		l.setForeground(mutedText());
		return l;
	}

	public static JLabel hint(String text) {
		JLabel l = muted(text);
		l.setFont(l.getFont().deriveFont(11f));
		return l;
	}

	public static JLabel title(String text, float size) {
		JLabel l = new JLabel(text);
		l.setFont(l.getFont().deriveFont(Font.BOLD, size));
		if (isActive()) {
			l.setForeground(TEXT_STRONG);
		}
		return l;
	}

	public static JLabel section(String text) {
		JLabel l = new JLabel(text.toUpperCase());
		l.setFont(l.getFont().deriveFont(Font.BOLD, 11f));
		l.setForeground(isActive() ? CYAN : Ui.accent(Ui.Kind.INFO));
		l.setBorder(BorderFactory.createEmptyBorder(6, 0, 2, 0));
		return l;
	}

	public static JLabel mono(String text) {
		JLabel l = new JLabel(text);
		l.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
		l.setForeground(mutedText());
		return l;
	}

	public static void field(JComponent c) {
		style(c, "background: " + hex(FIELD) + "; foreground: " + hex(TEXT) + "; borderColor: " + hex(CARD_BORDER) +
			"; focusedBorderColor: " + hex(PRIMARY) + "; arc: " + RADIUS + "; focusWidth: 0; placeholderForeground: " +
			hex(TEXT_PLACEHOLDER));
		if (c instanceof javax.swing.text.JTextComponent tc && isActive()) {
			tc.setBackground(FIELD);
			tc.setForeground(TEXT);
			tc.setCaretColor(TEXT);
			tc.setSelectionColor(withAlpha(PRIMARY, 0.5));
			tc.setSelectedTextColor(TEXT_STRONG);
		}
	}

	public static void checkbox(JCheckBox box) {
		box.setFocusable(false);
		box.setOpaque(false);
		if (isActive()) {
			box.setForeground(TEXT);
			style(box, "icon.background: " + hex(FIELD) + "; icon.borderColor: " + hex(CHIP_BORDER) +
				"; icon.selectedBackground: " + hex(PRIMARY) + "; icon.selectedBorderColor: " + hex(PRIMARY) +
				"; icon.checkmarkColor: #FFFFFF; icon.focusWidth: 0; icon.arc: 3");
		}
	}

	/** Flat underlined tabs (pink underline for the active tab). */
	public static void tabs(JTabbedPane tabs) {
		tabs.setFocusable(false);
		tabs.setOpaque(false);
		if (!isActive()) {
			return;
		}
		tabs.putClientProperty("JTabbedPane.tabType", "underlined");
		style(tabs, "background: " + hex(CARD) + "; foreground: " + hex(TEXT_MUTED) + "; selectedForeground: " +
			hex(TEXT_STRONG) + "; underlineColor: " + hex(PINK) + "; inactiveUnderlineColor: " + hex(CARD) +
			"; contentSeparatorHeight: 1; contentAreaColor: " + hex(CARD_BORDER) + "; tabHeight: 26; tabInsets: 3,0,3,0; tabAreaInsets: 0,0,0,0" +
			"; tabSelectionHeight: 2; disabledForeground: " + hex(TEXT_PLACEHOLDER) + "; hoverColor: " + hex(CARD) +
			"; focusColor: " + hex(CARD) + "; selectedBackground: " + hex(CARD) + "; showTabSeparators: false");
		tabs.putClientProperty("JTabbedPane.tabInsets", new Insets(3, 0, 3, 14));
	}

	/** Transparent, borderless scroll pane + table/list surface. */
	public static void flat(JScrollPane scroll) {
		scroll.setBorder(BorderFactory.createEmptyBorder());
		scroll.setOpaque(false);
		scroll.getViewport().setOpaque(false);
		if (isActive()) {
			scroll.getViewport().setBackground(CARD);
			style(scroll.getVerticalScrollBar(), "track: " + hex(CARD) + "; thumb: " + hex(CHIP_BORDER) + "; width: 8; thumbArc: 8; thumbInsets: 0,0,0,0; trackArc: 8");
			style(scroll.getHorizontalScrollBar(), "track: " + hex(CARD) + "; thumb: " + hex(CHIP_BORDER) + "; width: 8; thumbArc: 8; thumbInsets: 0,0,0,0; trackArc: 8");
		}
	}

	public static void table(JTable table) {
		table.setRowHeight(ROW_HEIGHT);
		table.setShowGrid(false);
		table.setIntercellSpacing(new Dimension(0, 0));
		if (isActive()) {
			table.setBackground(INK);
			table.setForeground(TEXT);
			table.setSelectionBackground(withAlpha(CYAN, 0.12));
			table.setSelectionForeground(TEXT_STRONG);
			table.setOpaque(false);
			table.getTableHeader().setBackground(INK);
			table.getTableHeader().setForeground(TEXT_MUTED);
			style(table, "background: " + hex(INK) + "; selectionBackground: " + hexa(CYAN, 0.12) + "; selectionInactiveBackground: " +
				hexa(CYAN, 0.12) + "; selectionForeground: " + hex(TEXT_STRONG) + "; selectionInactiveForeground: " + hex(TEXT_STRONG) +
				"; cellFocusColor: " + hex(INK));
		}
	}

	// ---------------------------------------------------------------- renderers

	/** Table/list cell painting the 2 px cyan edge on the selected row's first column (ink only). */
	public static final class RowRenderer extends DefaultTableCellRenderer {
		private static final long serialVersionUID = 1L;
		private final boolean mutedColumn;
		private final boolean edge;
		private final Font font;
		private boolean selectedRow;

		public RowRenderer(boolean mutedColumn, boolean edge, Font font) {
			this.mutedColumn = mutedColumn;
			this.edge = edge;
			this.font = font;
		}

		@Override
		public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus,
				int row, int column) {
			super.getTableCellRendererComponent(table, value, isSelected, false, row, column);
			selectedRow = isSelected;
			setBorder(BorderFactory.createEmptyBorder(0, edge ? 8 : 4, 0, 4));
			if (font != null) {
				setFont(font);
			}
			if (isActive()) {
				setOpaque(false);
				setForeground(mutedColumn ? TEXT_MUTED : isSelected ? TEXT_STRONG : TEXT);
			}
			return this;
		}

		@Override
		protected void paintComponent(Graphics g) {
			if (isActive() && selectedRow) {
				g.setColor(withAlpha(CYAN, 0.12));
				g.fillRect(0, 0, getWidth(), getHeight());
				if (edge) {
					g.setColor(CYAN);
					g.fillRect(0, 0, 2, getHeight());
				}
			}
			super.paintComponent(g);
		}
	}

	/** 4 px rounded bar on a track; the ratio comes from the row value. */
	public static final class BarRenderer extends JComponent implements TableCellRenderer {
		private static final long serialVersionUID = 1L;
		private final ToDoubleFunction<Object> ratio;
		private final Color color;
		private double value;
		private boolean selected;
		private boolean present;

		public BarRenderer(ToDoubleFunction<Object> ratio, Color color) {
			this.ratio = ratio;
			this.color = color;
			setOpaque(false);
		}

		@Override
		public Component getTableCellRendererComponent(JTable table, Object v, boolean isSelected, boolean hasFocus, int row,
				int column) {
			present = v != null;
			value = present ? Math.max(0, Math.min(1, ratio.applyAsDouble(v))) : 0;
			selected = isSelected;
			return this;
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			if (selected && isActive()) {
				g2.setColor(withAlpha(CYAN, 0.12));
				g2.fillRect(0, 0, getWidth(), getHeight());
			}
			if (present) {
				int x = 4;
				int w = Math.max(0, getWidth() - 8);
				int y = getHeight() / 2 - 2;
				g2.setColor(isActive() ? TRACK : withAlpha(Ui.accent(Ui.Kind.MUTED), 0.3));
				g2.fillRoundRect(x, y, w, 4, 4, 4);
				if (value > 0) {
					g2.setColor(color);
					g2.fillRoundRect(x, y, Math.max(4, (int) Math.round(w * value)), 4, 4, 4);
				}
			}
			g2.dispose();
		}
	}

	/** Log scale: 1 file is a sliver, the most common group in the list is full. */
	public static double occurrenceRatio(long count, long max) {
		if (max <= 0) {
			return 0;
		}
		if (count <= 0) {
			return 0.03;
		}
		return Math.max(0.03, Math.min(1.0, Math.log10(count + 1) / Math.log10(max + 1)));
	}

	/** 120×6 gradient bar + bold percentage (compare dialog). */
	public static final class Meter extends JPanel {
		private static final long serialVersionUID = 1L;
		private final JLabel label = new JLabel("0%");
		private double value;
		private final JComponent bar = new JComponent() {
			private static final long serialVersionUID = 1L;

			@Override
			protected void paintComponent(Graphics g) {
				Graphics2D g2 = (Graphics2D) g.create();
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				g2.setColor(isActive() ? TRACK : withAlpha(Ui.accent(Ui.Kind.MUTED), 0.3));
				g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
				g2.setPaint(new GradientPaint(0, 0, PRIMARY, getWidth(), 0, CYAN));
				g2.fillRoundRect(0, 0, (int) Math.round(getWidth() * value), getHeight(), 6, 6);
				g2.dispose();
			}
		};

		public Meter() {
			super(new FlowLayout(FlowLayout.LEFT, 8, 0));
			setOpaque(false);
			bar.setPreferredSize(new Dimension(120, 6));
			label.setFont(label.getFont().deriveFont(Font.BOLD));
			label.setForeground(isActive() ? CYAN : Ui.accent(Ui.Kind.INFO));
			add(bar);
			add(label);
		}

		public void setValue(double ratio) {
			value = Math.max(0, Math.min(1, ratio));
			label.setText(Math.round(value * 100) + "%");
			bar.repaint();
		}
	}

	// ---------------------------------------------------------------- resources

	public static Icon shieldIcon(int size) {
		URL url = Brand.class.getResource("/images/shield-" + size + ".png");
		return url == null ? null : new ImageIcon(url);
	}

	/** The shield scaled to a height (uses the 64/128 px sources). */
	public static Icon shieldScaled(int height) {
		URL url = Brand.class.getResource(height > 64 ? "/images/shield-128.png" : "/images/shield-64.png");
		if (url == null) {
			return null;
		}
		ImageIcon icon = new ImageIcon(url);
		int w = Math.max(1, icon.getIconWidth() * height / Math.max(1, icon.getIconHeight()));
		return new ImageIcon(icon.getImage().getScaledInstance(w, height, Image.SCALE_SMOOTH));
	}

	// ---------------------------------------------------------------- layout

	/** FlowLayout that reports a wrapped preferred height (chips rows). */
	public static final class WrapLayout extends FlowLayout {
		private static final long serialVersionUID = 1L;

		public WrapLayout(int hgap, int vgap) {
			super(FlowLayout.LEFT, hgap, vgap);
		}

		@Override
		public Dimension preferredLayoutSize(Container target) {
			return layoutSize(target, true);
		}

		@Override
		public Dimension minimumLayoutSize(Container target) {
			Dimension d = layoutSize(target, false);
			d.width -= getHgap() + 1;
			return d;
		}

		private Dimension layoutSize(Container target, boolean preferred) {
			synchronized (target.getTreeLock()) {
				int targetWidth = target.getWidth();
				Container parent = target.getParent();
				while (targetWidth == 0 && parent != null) {
					targetWidth = parent.getWidth();
					parent = parent.getParent();
				}
				if (targetWidth == 0) {
					targetWidth = Integer.MAX_VALUE;
				}
				Insets insets = target.getInsets();
				int maxWidth = targetWidth - (insets.left + insets.right + getHgap() * 2);
				Dimension dim = new Dimension(0, 0);
				int rowWidth = 0;
				int rowHeight = 0;
				for (int i = 0; i < target.getComponentCount(); i++) {
					Component c = target.getComponent(i);
					if (!c.isVisible()) {
						continue;
					}
					Dimension d = preferred ? c.getPreferredSize() : c.getMinimumSize();
					if (rowWidth + d.width > maxWidth && rowWidth > 0) {
						dim.width = Math.max(dim.width, rowWidth);
						dim.height += rowHeight + getVgap();
						rowWidth = 0;
						rowHeight = 0;
					}
					if (rowWidth != 0) {
						rowWidth += getHgap();
					}
					rowWidth += d.width;
					rowHeight = Math.max(rowHeight, d.height);
				}
				dim.width = Math.max(dim.width, rowWidth);
				dim.height += rowHeight;
				dim.width += insets.left + insets.right + getHgap() * 2;
				dim.height += insets.top + insets.bottom + getVgap() * 2;
				JScrollPane scroll = (JScrollPane) javax.swing.SwingUtilities.getAncestorOfClass(JScrollPane.class, target);
				if (scroll != null && target.isValid()) {
					dim.width -= getHgap() + 1;
				}
				return dim;
			}
		}
	}

	/** Centred label helper. */
	public static JLabel centred(JLabel l) {
		l.setHorizontalAlignment(SwingConstants.CENTER);
		l.setAlignmentX(Component.CENTER_ALIGNMENT);
		return l;
	}
}
