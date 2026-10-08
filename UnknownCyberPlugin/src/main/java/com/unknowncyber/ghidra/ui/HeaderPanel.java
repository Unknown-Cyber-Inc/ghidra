package com.unknowncyber.ghidra.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JProgressBar;

import com.unknowncyber.ghidra.model.AnalysisVersion;
import com.unknowncyber.ghidra.model.UploadStatus;
import com.unknowncyber.ghidra.ui.Brand.Card;
import com.unknowncyber.ghidra.ui.Brand.Pill;
import com.unknowncyber.ghidra.ui.Brand.VersionChip;
import com.unknowncyber.ghidra.ui.Ui.Kind;

/**
 * Header card (design 1b): shield + file identity + status pill, analysis-version chips with a hint,
 * the primary Upload button with the secondary actions, and the upload progress strip.
 */
public final class HeaderPanel extends JPanel {

	private static final long serialVersionUID = 1L;
	private static final int MAX_VISIBLE_CHIPS = 4;

	private final JLabel logo = new JLabel();
	private final JLabel name = Brand.title("No program", 14f);
	private final JLabel hash = Brand.mono("");
	private final JButton copy = Brand.link("⧉");
	private final Pill status = new Pill("Not configured", Kind.MUTED);
	private final JPanel chips = new JPanel(new Brand.WrapLayout(6, 6));
	private final ButtonGroup group = new ButtonGroup();
	private final Map<String, VersionChip> chipById = new LinkedHashMap<>();
	private final JLabel versionHint = Brand.hint("");
	private final JButton upload = Brand.primary("Upload…");
	private final JButton refresh = Brand.secondary("⟳", "Refresh from server");
	private final JButton dashboard = Brand.secondary("Dashboard ↗", "Open in the Unknown Cyber dashboard");
	private final JButton settings = Brand.secondary("⚙", "Settings");
	private final UploadStrip strip = new UploadStrip();
	private final List<AnalysisVersion> versions = new ArrayList<>();
	private String selectedId;
	private String md5 = "";
	private boolean updating;
	private Consumer<AnalysisVersion> onVersion = v -> {
	};

	public HeaderPanel() {
		super(new BorderLayout());
		setOpaque(false);
		Card card = new Card();
		card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));

		// Row A: logo · title column · status pill
		JPanel rowA = new JPanel(new BorderLayout(10, 0));
		rowA.setOpaque(false);
		Icon shield = Brand.shieldScaled(35);
		if (shield != null) {
			logo.setIcon(shield);
			rowA.add(logo, BorderLayout.WEST);
		}
		JPanel titles = new JPanel();
		titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
		titles.setOpaque(false);
		JPanel sub = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
		sub.setOpaque(false);
		hash.setFont(hash.getFont().deriveFont(11f));
		copy.setToolTipText("Copy MD5");
		copy.setFont(copy.getFont().deriveFont(11f));
		copy.setForeground(Brand.mutedText());
		sub.add(hash);
		sub.add(copy);
		name.setAlignmentX(LEFT_ALIGNMENT);
		sub.setAlignmentX(LEFT_ALIGNMENT);
		titles.add(name);
		titles.add(Box.createVerticalStrut(3));
		titles.add(sub);
		rowA.add(titles, BorderLayout.CENTER);
		JPanel pillHost = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
		pillHost.setOpaque(false);
		pillHost.add(status);
		rowA.add(pillHost, BorderLayout.EAST);

		// Row B: version chips + hint
		chips.setOpaque(false);
		versionHint.setVisible(false);

		// Row C: actions
		JPanel rowC = new JPanel(new BorderLayout(8, 0));
		rowC.setOpaque(false);
		rowC.add(upload, BorderLayout.CENTER);
		JPanel side = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
		side.setOpaque(false);
		side.add(refresh);
		side.add(dashboard);
		side.add(settings);
		rowC.add(side, BorderLayout.EAST);

		rowA.setAlignmentX(LEFT_ALIGNMENT);
		chips.setAlignmentX(LEFT_ALIGNMENT);
		versionHint.setAlignmentX(LEFT_ALIGNMENT);
		rowC.setAlignmentX(LEFT_ALIGNMENT);
		strip.setAlignmentX(LEFT_ALIGNMENT);
		card.add(rowA);
		card.add(Box.createVerticalStrut(10));
		card.add(chips);
		card.add(versionHint);
		card.add(Box.createVerticalStrut(10));
		card.add(rowC);
		card.add(strip);
		rowA.setMaximumSize(new Dimension(Integer.MAX_VALUE, rowA.getPreferredSize().height + 6));
		rowC.setMaximumSize(new Dimension(Integer.MAX_VALUE, rowC.getPreferredSize().height));
		add(card, BorderLayout.CENTER);

		copy.addActionListener(e -> Ui.copyToClipboard(md5));
		setFile(null, "", 0, "");
		setVersions(List.of(), null);
	}

	// ---------------------------------------------------------------- wiring

	public JButton uploadButton() {
		return upload;
	}

	public JButton refreshButton() {
		return refresh;
	}

	public JButton dashboardButton() {
		return dashboard;
	}

	public JButton settingsButton() {
		return settings;
	}

	public void onVersionChanged(Consumer<AnalysisVersion> handler) {
		onVersion = handler;
	}

	public UploadStrip strip() {
		return strip;
	}

	// ---------------------------------------------------------------- state

	public void setFile(String fileName, String newMd5) {
		setFile(fileName, newMd5, 0, "");
	}

	/** File name, md5 and the "x86 · PE" subline. */
	public void setFile(String fileName, String newMd5, int archBits, String format) {
		md5 = newMd5 == null ? "" : newMd5;
		name.setText(fileName == null || fileName.isBlank() ? "No program" : fileName);
		name.setToolTipText(fileName);
		List<String> parts = new ArrayList<>();
		if (!md5.isEmpty()) {
			parts.add("md5 " + Ui.shortHash(md5, 12));
		}
		if (archBits == 32) {
			parts.add("x86");
		}
		else if (archBits == 64) {
			parts.add("x64");
		}
		if (format != null && !format.isBlank()) {
			parts.add(format);
		}
		hash.setText(String.join(" · ", parts));
		hash.setToolTipText(md5);
		copy.setVisible(!md5.isEmpty());
	}

	public void setStatus(String text, Kind kind) {
		status.set(text, kind);
	}

	public void setActionsEnabled(boolean uploadOn, boolean refreshOn, boolean dashboardOn) {
		upload.setEnabled(uploadOn);
		refresh.setEnabled(refreshOn);
		dashboard.setEnabled(dashboardOn);
	}

	public void setVersions(List<AnalysisVersion> list, String requested) {
		String selected = requested;
		updating = true;
		try {
			versions.clear();
			versions.addAll(list);
			for (VersionChip chip : chipById.values()) {
				group.remove(chip);
			}
			chipById.clear();
			chips.removeAll();
			chips.setVisible(!versions.isEmpty());
			if (versions.isEmpty()) {
				selectedId = null;
				return;
			}
			final String wanted = selected;
			if (wanted == null || versions.stream().noneMatch(v -> v.binaryId().equals(wanted))) {
				selected = versions.get(versions.size() - 1).binaryId();
			}
			selectedId = selected;
			List<AnalysisVersion> visible = versions;
			List<AnalysisVersion> overflow = new ArrayList<>();
			if (versions.size() > MAX_VISIBLE_CHIPS) {
				visible = new ArrayList<>(versions.subList(versions.size() - 3, versions.size()));
				overflow = new ArrayList<>(versions.subList(0, versions.size() - 3));
				final String sel = selected;
				AnalysisVersion chosen = overflow.stream().filter(v -> v.binaryId().equals(sel)).findFirst().orElse(null);
				if (chosen != null) {
					overflow.remove(chosen);
					visible.set(0, chosen);
				}
			}
			for (AnalysisVersion v : visible) {
				addChip(v);
			}
			if (!overflow.isEmpty()) {
				JButton more = Brand.secondary("+" + overflow.size() + " ▾", "Older versions");
				more.setFont(more.getFont().deriveFont(11f));
				List<AnalysisVersion> rest = overflow;
				more.addActionListener(e -> {
					JPopupMenu menu = new JPopupMenu();
					for (AnalysisVersion v : rest) {
						JMenuItem item = new JMenuItem(label(v));
						item.setToolTipText(v.binaryId());
						item.addActionListener(a -> selectOverflow(v.binaryId()));
						menu.add(item);
					}
					menu.show(more, 0, more.getHeight());
				});
				chips.add(more);
			}
			VersionChip chip = chipById.get(selected);
			if (chip != null) {
				chip.setSelected(true);
			}
		}
		finally {
			updating = false;
			chips.revalidate();
			chips.repaint();
		}
		setVersionHint("", false);
	}

	private void addChip(AnalysisVersion v) {
		VersionChip chip = new VersionChip(label(v));
		chip.setToolTipText(v.binaryId());
		chip.addItemListener(e -> {
			if (chip.isSelected() && !updating && !v.binaryId().equals(selectedId)) {
				selectedId = v.binaryId();
				onVersion.accept(currentVersion());
			}
		});
		group.add(chip);
		chips.add(chip);
		chipById.put(v.binaryId(), chip);
	}

	private void selectOverflow(String binaryId) {
		setVersions(new ArrayList<>(versions), binaryId);
		onVersion.accept(currentVersion());
	}

	public AnalysisVersion currentVersion() {
		return versions.stream().filter(v -> v.binaryId().equals(selectedId)).findFirst().orElse(null);
	}

	public void setVersionHint(String text) {
		setVersionHint(text, false);
	}

	/** Caption under the chips; {@code match=true} renders "✓ …" in cyan. */
	public void setVersionHint(String text, boolean match) {
		String t = text == null ? "" : text;
		if (!t.isEmpty() && match) {
			t = "✓ " + t;
		}
		versionHint.setText(t);
		versionHint.setForeground(match ? (Brand.isActive() ? Brand.CYAN : Ui.accent(Kind.INFO)) : Brand.mutedText());
		versionHint.setVisible(!t.isEmpty());
	}

	static String label(AnalysisVersion v) {
		if (v.isOriginal()) {
			return "Original · " + Ui.shortHash(v.binaryId(), 8).replace("…", "");
		}
		if ("container".equals(v.kind())) {
			return "Processing · " + v.label();
		}
		String ts = v.timestamp();
		if (ts != null && ts.length() >= 16) {
			String stamp = ts.replace('T', ' ');
			return "Disasm · " + stamp.substring(5, 16); // MM-DD HH:MM
		}
		return "Upload · " + v.label();
	}

	/** Pipeline status chips + gradient progress bar for the most recent upload. */
	public static final class UploadStrip extends JPanel {
		private static final long serialVersionUID = 1L;
		private final JLabel title = Brand.hint("");
		private final JPanel chips = new JPanel(new Brand.WrapLayout(6, 4));
		private final JProgressBar progress = new JProgressBar();

		UploadStrip() {
			setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
			setOpaque(false);
			setBorder(BorderFactory.createCompoundBorder(
				Brand.isActive() ? BorderFactory.createLineBorder(Brand.CARD_BORDER) : BorderFactory.createEtchedBorder(),
				BorderFactory.createEmptyBorder(6, 8, 6, 8)));
			chips.setOpaque(false);
			progress.setIndeterminate(true);
			progress.setBorderPainted(false);
			progress.setPreferredSize(new Dimension(100, 4));
			progress.setMaximumSize(new Dimension(Integer.MAX_VALUE, 4));
			if (Brand.isActive()) {
				progress.setBackground(Brand.TRACK);
				progress.setForeground(Brand.PRIMARY);
				progress.putClientProperty("FlatLaf.style", "background: #2A1C3E; foreground: #329DB6; arc: 4; horizontalSize: 100,4");
			}
			title.setAlignmentX(LEFT_ALIGNMENT);
			chips.setAlignmentX(LEFT_ALIGNMENT);
			progress.setAlignmentX(LEFT_ALIGNMENT);
			add(title);
			add(Box.createVerticalStrut(4));
			add(chips);
			add(Box.createVerticalStrut(4));
			add(progress);
			setVisible(false);
		}

		@Override
		protected void paintComponent(java.awt.Graphics g) {
			if (Brand.isActive()) {
				g.setColor(Brand.INK);
				g.fillRect(0, 0, getWidth(), getHeight());
			}
			super.paintComponent(g);
		}

		public void show(UploadStatus s) {
			chips.removeAll();
			String state = s.status() == null ? "" : s.status().toLowerCase();
			String headline = switch (state) {
				case "success" -> "Processing finished";
				case "failure" -> "Processing failed";
				case "pending" -> "Processing…";
				default -> "Status: " + s.status();
			};
			title.setText(headline + " · " + Ui.shortHash(s.binaryId(), 14));
			title.setToolTipText(s.binaryId());
			for (Map.Entry<String, String> e : s.pipeline().entrySet()) {
				chips.add(Brand.Chip.stage(UploadStatus.pipelineLabel(e.getKey()) + ": " + e.getValue(), stageKind(e.getValue())));
			}
			if (s.pipeline().isEmpty()) {
				chips.add(Brand.Chip.stage(s.status(), stageKind(s.status())));
			}
			progress.setVisible("pending".equals(state));
			setVisible(true);
			revalidate();
			repaint();
		}

		public void clear() {
			setVisible(false);
		}

		private static Kind stageKind(String value) {
			String v = value == null ? "" : value.toLowerCase();
			return switch (v) {
				case "success", "done", "complete", "completed", "finished" -> Kind.SUCCESS;
				case "failure", "failed", "error" -> Kind.ERROR;
				case "pending", "running", "processing", "queued", "started" -> Kind.INFO;
				default -> Kind.MUTED;
			};
		}
	}

}
