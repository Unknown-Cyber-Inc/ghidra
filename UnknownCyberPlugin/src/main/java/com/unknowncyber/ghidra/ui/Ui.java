package com.unknowncyber.ghidra.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.net.URI;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.UIManager;

import ghidra.util.Msg;

/** Small, theme-aware UI helpers shared by the panels. */
public final class Ui {

	public enum Kind {
		INFO, SUCCESS, WARNING, ERROR, MUTED
	}

	private Ui() {
	}

	public static boolean isDark() {
		Color bg = UIManager.getColor("Panel.background");
		if (bg == null) {
			return false;
		}
		double luminance = 0.299 * bg.getRed() + 0.587 * bg.getGreen() + 0.114 * bg.getBlue();
		return luminance < 128;
	}

	public static Color accent(Kind kind) {
		boolean dark = isDark();
		return switch (kind) {
			case INFO -> dark ? new Color(0x7a, 0xa6, 0xff) : new Color(0x2f, 0x6f, 0xed);
			case SUCCESS -> dark ? new Color(0x5f, 0xd3, 0x8a) : new Color(0x1f, 0x8f, 0x4e);
			case WARNING -> dark ? new Color(0xff, 0xb8, 0x4d) : new Color(0xb2, 0x6a, 0x00);
			case ERROR -> dark ? new Color(0xff, 0x7b, 0x7b) : new Color(0xc6, 0x28, 0x28);
			default -> dark ? new Color(0x9c, 0xa3, 0xaf) : new Color(0x6b, 0x72, 0x80);
		};
	}

	public static Color withAlpha(Color c, int alpha) {
		return new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha);
	}

	public static Font monospace(Component c) {
		Font base = c.getFont() != null ? c.getFont() : UIManager.getFont("Label.font");
		return new Font(Font.MONOSPACED, Font.PLAIN, base == null ? 12 : base.getSize());
	}

	public static JLabel heading(String text) {
		JLabel l = new JLabel(text);
		l.setFont(l.getFont().deriveFont(Font.BOLD));
		return l;
	}

	public static JLabel muted(String text) {
		JLabel l = new JLabel(text);
		l.setForeground(accent(Kind.MUTED));
		return l;
	}

	public static String shortHash(String value, int keep) {
		if (value == null) {
			return "";
		}
		return value.length() <= keep ? value : value.substring(0, keep) + "…";
	}

	public static void copyToClipboard(String text) {
		Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text == null ? "" : text), null);
	}

	public static void openUrl(Component parent, String url) {
		try {
			if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
				Desktop.getDesktop().browse(new URI(url));
				return;
			}
		}
		catch (Exception e) {
			Msg.debug(Ui.class, "browse failed: " + e.getMessage());
		}
		copyToClipboard(url);
		Msg.showInfo(Ui.class, parent, "Open in browser", "Could not open a browser. The URL was copied to the clipboard:\n" + url);
	}

	public static JPanel toolbar(JComponent... items) {
		JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
		p.setOpaque(false);
		for (JComponent c : items) {
			p.add(c);
		}
		return p;
	}

	public static JButton smallButton(String text, String tooltip) {
		JButton b = new JButton(text);
		b.setToolTipText(tooltip);
		b.setFocusable(false);
		b.setMargin(new java.awt.Insets(2, 8, 2, 8));
		return b;
	}

	public static Component hstrut(int w) {
		return Box.createHorizontalStrut(w);
	}

	public static Dimension dim(int w, int h) {
		return new Dimension(w, h);
	}

	/** A rounded "chip" label for statuses and tags. */
	public static final class Chip extends JLabel {
		private static final long serialVersionUID = 1L;
		private Kind kind;

		public Chip(String text, Kind kind) {
			super(text);
			setOpaque(false);
			setBorder(BorderFactory.createEmptyBorder(2, 9, 2, 9));
			setFont(getFont().deriveFont(Font.PLAIN, Math.max(10f, getFont().getSize() - 1f)));
			setKind(kind);
		}

		public void setKind(Kind kind) {
			this.kind = kind;
			setForeground(accent(kind));
			repaint();
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			Color c = accent(kind);
			int h = getHeight();
			g2.setColor(withAlpha(c, 40));
			g2.fillRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
			g2.setColor(withAlpha(c, 120));
			g2.drawRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
			g2.dispose();
			super.paintComponent(g);
		}
	}
}
