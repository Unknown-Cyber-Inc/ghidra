package com.unknowncyber.ghidra.ui;

import java.awt.Component;
import java.awt.Font;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;

import docking.DialogComponentProvider;
import docking.DockingWindowManager;

/** Choose what to upload. Replaces the chain of option popups of the previous version. */
public final class UploadDialog extends DialogComponentProvider {

	public enum Choice {
		BINARY, DISASSEMBLY
	}

	private final JRadioButton binary = new JRadioButton("Original binary");
	private final JRadioButton disassembly = new JRadioButton("Disassembly export");
	private final JCheckBox skipUnpack = new JCheckBox("Skip unpacking on the server");
	private Choice result;

	private final Brand.Card binaryCard;
	private final Brand.Card disasmCard;

	private UploadDialog(boolean binaryAvailable, boolean analyzed) {
		super("Upload to Unknown Cyber", true, false, true, false);
		JPanel panel = new JPanel();
		panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
		panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 8, 12));
		if (Brand.isActive()) {
			panel.setBackground(Brand.INK);
		}
		ButtonGroup group = new ButtonGroup();
		group.add(binary);
		group.add(disassembly);

		binaryCard = option(binary, binaryAvailable, "Upload the executable itself. The server unpacks and disassembles it.",
			binaryAvailable ? null : "The original file is not available on disk.", skipUnpack);
		skipUnpack.setToolTipText("Enable when the file is not packed, or to analyse the raw file as-is.");
		Brand.checkbox(skipUnpack);
		panel.add(binaryCard);
		panel.add(Box.createVerticalStrut(10));
		disasmCard = option(disassembly, analyzed,
			"Export procedures, basic blocks and control flow from this program and upload them.",
			analyzed ? null : "Run auto-analysis first.", null);
		panel.add(disasmCard);
		panel.setPreferredSize(new java.awt.Dimension(500, panel.getPreferredSize().height));

		if (binaryAvailable) {
			binary.setSelected(true);
		}
		else if (analyzed) {
			disassembly.setSelected(true);
		}
		binary.addActionListener(e -> sync());
		disassembly.addActionListener(e -> sync());
		sync();

		addWorkPanel(panel);
		addOKButton();
		addCancelButton();
		setOkButtonText("Upload");
		setOkEnabled(binaryAvailable || analyzed);
	}

	/** One option card: bold radio title, muted description, optional warning and extra control. */
	private Brand.Card option(JRadioButton radio, boolean enabled, String description, String disabledReason, Component extra) {
		Brand.Card card = new Brand.Card() {
			private static final long serialVersionUID = 1L;

			@Override
			protected void paintComponent(java.awt.Graphics g) {
				if (Brand.isActive()) {
					java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
					g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
					boolean on = radio.isSelected();
					g2.setColor(on ? Brand.withAlpha(Brand.PRIMARY, 0.10) : Brand.CARD);
					g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, Brand.RADIUS_CARD, Brand.RADIUS_CARD);
					g2.setColor(on ? Brand.PRIMARY : Brand.CARD_BORDER);
					g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, Brand.RADIUS_CARD, Brand.RADIUS_CARD);
					g2.dispose();
					return; // skip Card's own fill
				}
				super.paintComponent(g);
			}
		};
		card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
		card.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
		card.setAlignmentX(Component.LEFT_ALIGNMENT);
		radio.setFont(radio.getFont().deriveFont(Font.BOLD));
		radio.setEnabled(enabled);
		radio.setOpaque(false);
		radio.setFocusable(false);
		if (Brand.isActive()) {
			radio.setForeground(enabled ? Brand.TEXT_STRONG : Brand.TEXT_PLACEHOLDER);
			radio.putClientProperty("FlatLaf.style", "icon.background: #0F0619; icon.borderColor: #3A2A55; icon.selectedBackground: #0F0619;" +
				" icon.selectedBorderColor: #55E0FA; icon.checkmarkColor: #55E0FA; icon.focusWidth: 0; icon.centerDiameter: 8");
		}
		radio.setAlignmentX(Component.LEFT_ALIGNMENT);
		card.add(radio);
		JLabel desc = Brand.muted("<html><div style='width:400px'>" + description + "</div></html>");
		card.add(indent(desc));
		if (disabledReason != null) {
			JLabel warn = new JLabel("<html><div style='width:400px'>" + disabledReason + "</div></html>");
			warn.setForeground(Brand.status(Ui.Kind.WARNING));
			card.add(indent(warn));
		}
		if (extra != null) {
			card.add(indent(extra));
		}
		card.addMouseListener(new java.awt.event.MouseAdapter() {
			@Override
			public void mousePressed(java.awt.event.MouseEvent e) {
				if (radio.isEnabled()) {
					radio.setSelected(true);
					sync();
				}
			}
		});
		return card;
	}

	private static JPanel indent(Component c) {
		JPanel p = new JPanel();
		p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS));
		p.setOpaque(false);
		p.setBorder(BorderFactory.createEmptyBorder(2, 24, 2, 0));
		p.add(c);
		p.add(Box.createHorizontalGlue());
		p.setAlignmentX(Component.LEFT_ALIGNMENT);
		return p;
	}

	private void sync() {
		skipUnpack.setEnabled(binary.isSelected());
		binaryCard.repaint();
		disasmCard.repaint();
	}

	@Override
	protected void okCallback() {
		result = binary.isSelected() ? Choice.BINARY : disassembly.isSelected() ? Choice.DISASSEMBLY : null;
		close();
	}

	@Override
	protected void cancelCallback() {
		result = null;
		close();
	}

	public record Selection(Choice choice, boolean skipUnpack) {
	}

	/** @return the selection, or null when cancelled. */
	public static Selection ask(Component parent, boolean binaryAvailable, boolean analyzed) {
		UploadDialog dialog = new UploadDialog(binaryAvailable, analyzed);
		DockingWindowManager.showDialog(parent, dialog);
		return dialog.result == null ? null : new Selection(dialog.result, dialog.skipUnpack.isSelected());
	}
}
