package com.unknowncyber.ghidra.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

import com.unknowncyber.ghidra.ui.Ui.Kind;

/** One-line inline message with an optional action; replaces most modal popups. Hidden when empty. */
public final class Banner extends JPanel {

	private static final long serialVersionUID = 1L;

	private final JLabel label = new JLabel();
	private final JButton action = Brand.secondary("", null);
	private final JButton close = Brand.link("✕");
	private Runnable actionHandler;
	private Color color = Ui.accent(Kind.INFO);

	public Banner() {
		super(new BorderLayout(8, 0));
		close.setToolTipText("Dismiss");
		close.setForeground(Brand.mutedText());
		label.setVerticalAlignment(JLabel.TOP);
		add(label, BorderLayout.CENTER);
		JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
		right.setOpaque(false);
		right.add(action);
		right.add(close);
		add(right, BorderLayout.EAST);
		action.setVisible(false);
		action.setFocusable(false);
		action.addActionListener(e -> {
			if (actionHandler != null) {
				actionHandler.run();
			}
		});
		close.addActionListener(e -> clear());
		setVisible(false);
	}

	public void show(Kind kind, String text, String actionLabel, Runnable handler) {
		Color c = Brand.status(kind);
		this.color = c;
		setOpaque(false);
		setBorder(BorderFactory.createEmptyBorder(7, 10, 7, 6));
		if (Brand.isActive()) {
			label.setForeground(Brand.TEXT);
		}
		label.setText("<html>" + escape(text) + "</html>");
		actionHandler = handler;
		action.setText(actionLabel == null ? "" : actionLabel);
		action.setVisible(actionLabel != null && handler != null);
		setVisible(true);
		revalidate();
		repaint();
	}

	public void info(String text) {
		show(Kind.INFO, text, null, null);
	}

	public void success(String text) {
		show(Kind.SUCCESS, text, null, null);
	}

	public void warning(String text) {
		show(Kind.WARNING, text, null, null);
	}

	public void error(String text) {
		show(Kind.ERROR, text, null, null);
	}

	public void clear() {
		label.setText("");
		actionHandler = null;
		setVisible(false);
		revalidate();
		repaint();
	}

	@Override
	protected void paintComponent(java.awt.Graphics g) {
		java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
		g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
		g2.setColor(Brand.withAlpha(color, Brand.isActive() ? 0.10 : 0.11));
		g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, Brand.RADIUS, Brand.RADIUS);
		g2.setColor(Brand.withAlpha(color, 0.55));
		g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, Brand.RADIUS, Brand.RADIUS);
		g2.dispose();
		super.paintComponent(g);
	}

	private static String escape(String s) {
		return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>");
	}
}
