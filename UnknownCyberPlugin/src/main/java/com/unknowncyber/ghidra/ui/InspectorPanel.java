package com.unknowncyber.ghidra.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.ListSelectionModel;

import com.unknowncyber.ghidra.api.MagicClient;
import com.unknowncyber.ghidra.model.FileMatch;
import com.unknowncyber.ghidra.model.ProcedureRow;
import com.unknowncyber.ghidra.model.SimilarProcedure;
import com.unknowncyber.ghidra.ui.AnnotationsPanel.Source;

/**
 * Details for the selected file or procedure.
 *
 * <p>Two tabs: <b>File</b> (notes, tags, similar files) and <b>Procedure</b> (overview, notes, tags,
 * similar procedures, procedure-group annotations). Navigating to another file or a remote procedure
 * from a similarity result shows a "Back" bar instead of opening colour-coded tabs.
 */
public final class InspectorPanel extends Brand.Card {

	private static final long serialVersionUID = 1L;
	private final JTabbedPane outer = new JTabbedPane();

	/** Identity of the procedure shown in the Procedure tab. */
	public record Target(String binaryId, String rva, String name, String hardHash, boolean local, ProcedureRow row) {
		public String key() {
			return binaryId + ":" + rva;
		}

		public String title() {
			return name == null || name.isBlank() ? rva : rva + " - " + name;
		}

		public Target withName(String newName) {
			return new Target(binaryId, rva, newName, hardHash, local, row == null ? null : row.withName(newName));
		}

		public static Target of(ProcedureRow r) {
			return new Target(r.binaryId(), r.startEa(), r.name(), r.hardHash(), true, r);
		}
	}

	private final Supplier<MagicClient> client;
	public final FileTab fileTab;
	public final ProcedureTab procedureTab;

	public InspectorPanel(Supplier<MagicClient> client) {
		this.client = client;
		fileTab = new FileTab();
		procedureTab = new ProcedureTab();
		Brand.tabs(outer);
		if (Brand.isActive()) {
			outer.putClientProperty("FlatLaf.style", "background: #1D1030; foreground: #9D93B0; selectedForeground: #55E0FA;" +
				" underlineColor: #55E0FA; inactiveUnderlineColor: #1D1030; contentSeparatorHeight: 1; contentAreaColor: #2F1F48;" +
				" tabHeight: 22; tabSelectionHeight: 2; hoverColor: #1D1030; focusColor: #1D1030; selectedBackground: #1D1030;" +
				" showTabSeparators: false; font: -1");
			outer.setFont(outer.getFont().deriveFont(11f));
		}
		outer.addTab("File", fileTab);
		outer.addTab("Procedure", procedureTab);
		add(outer, BorderLayout.CENTER);
		fileTab.onInspectFile(this::inspectFile);
		procedureTab.onInspectFile(this::inspectFile);
	}

	public void setSelectedComponent(Component c) {
		outer.setSelectedComponent(c);
	}

	public Component getSelectedComponent() {
		return outer.getSelectedComponent();
	}

	public void inspectFile(String binaryId) {
		if (binaryId == null || binaryId.isBlank()) {
			return;
		}
		fileTab.showFile(binaryId, false, null);
		outer.setSelectedComponent(fileTab);
	}

	public void showProcedure(Target target) {
		procedureTab.showProcedure(target, true);
		if (target != null) {
			outer.setSelectedComponent(procedureTab);
		}
	}

	/** "name" (bold 13 px) + "address" (monospace, muted) in one row. */
	static final class TitleRow extends JPanel {
		private static final long serialVersionUID = 1L;
		final JLabel name = Brand.title("", 13f);
		final JLabel address = Brand.mono("");
		final JLabel extra = Brand.hint("");
		final JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));

		TitleRow() {
			super(new BorderLayout(8, 0));
			setOpaque(false);
			JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
			left.setOpaque(false);
			left.add(name);
			left.add(address);
			left.add(extra);
			add(left, BorderLayout.CENTER);
			actions.setOpaque(false);
			add(actions, BorderLayout.EAST);
		}

		void set(String title, String addr, String extraText) {
			name.setText(title == null ? "" : title);
			address.setText(addr == null ? "" : addr);
			address.setVisible(addr != null && !addr.isEmpty());
			extra.setText(extraText == null ? "" : extraText);
			extra.setVisible(extraText != null && !extraText.isEmpty());
		}
	}

	// ======================================================================
	// Back bar
	// ======================================================================

	static final class BackBar extends JPanel {
		private static final long serialVersionUID = 1L;
		private final JLabel label = Brand.hint("");
		private final JButton back = Brand.link("← Back");

		BackBar(Runnable onBack) {
			super(new BorderLayout(8, 0));
			setOpaque(false);
			setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
			back.setFocusable(false);
			back.addActionListener(e -> onBack.run());
			add(back, BorderLayout.WEST);
			add(label, BorderLayout.CENTER);
			setVisible(false);
		}

		void setContext(String text) {
			label.setText(text == null ? "" : text);
			setVisible(text != null);
		}
	}

	// ======================================================================
	// File tab
	// ======================================================================

	public final class FileTab extends JPanel {
		private static final long serialVersionUID = 1L;
		private final Async async = new Async();
		private final BackBar back = new BackBar(this::goHome);
		private final TitleRow title = new TitleRow();
		private final JTabbedPane tabs = new JTabbedPane();
		private final AnnotationsPanel notes = new AnnotationsPanel();
		private final TagChips tags = new TagChips();
		private final DefaultListModel<FileMatch> matchesModel = new DefaultListModel<>();
		private final JList<FileMatch> matches = new JList<>(matchesModel);
		private final Banner matchesBanner = new Banner();
		private final JLabel matchesBusy = Ui.muted("");
		private final JButton inspectMatch = Brand.secondary("Inspect file", null);
		private final JButton prev = Brand.secondary("‹ Previous", null);
		private final JButton next = Brand.secondary("Next ›", null);
		private final JLabel pageLabel = Brand.hint("");
		private String binaryId = "";
		private String homeBinaryId = "";
		private String homeLabel;
		private int page = 1;
		private String loadedMatchesKey = "";
		private Consumer<String> onInspectFile = id -> {
		};

		FileTab() {
			super(new BorderLayout(0, 8));
			setOpaque(false);
			setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
			JPanel north = new JPanel();
			north.setLayout(new BoxLayout(north, BoxLayout.Y_AXIS));
			north.setOpaque(false);
			back.setAlignmentX(LEFT_ALIGNMENT);
			title.setAlignmentX(LEFT_ALIGNMENT);
			tags.setAlignmentX(LEFT_ALIGNMENT);
			north.add(back);
			north.add(title);
			north.add(Box.createVerticalStrut(6));
			north.add(tags);
			add(north, BorderLayout.NORTH);

			Brand.tabs(tabs);
			tabs.addTab("Notes", notes);
			tabs.addTab("Similar files", buildMatches());
			tabs.addChangeListener(e -> onTab(tabs.getSelectedIndex()));
			add(tabs, BorderLayout.CENTER);
			notes.onCountChanged(n -> tabs.setTitleAt(0, n > 0 ? "Notes " + n : "Notes"));
			setEnabled(false);
		}

		private JPanel buildMatches() {
			JPanel panel = new JPanel(new BorderLayout(0, 6));
			panel.setOpaque(false);
			panel.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
			JPanel north = new JPanel(new BorderLayout());
			north.setOpaque(false);
			north.add(matchesBanner, BorderLayout.NORTH);
			north.add(matchesBusy, BorderLayout.SOUTH);
			panel.add(north, BorderLayout.NORTH);
			matches.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
			matches.setCellRenderer(new SimilarPanel.BarRowRenderer<FileMatch>(m -> m.sha1().equals(binaryId) ? "This file  (" + m.label() + ")" : m.label(),
				FileMatch::maxSimilarity, FileMatch::sha1));
			matches.setFixedCellHeight(Brand.ROW_HEIGHT);
			if (Brand.isActive()) {
				matches.setBackground(Brand.CARD);
				matches.setSelectionBackground(Brand.withAlpha(Brand.CYAN, 0.12));
				matches.setSelectionForeground(Brand.TEXT_STRONG);
			}
			matches.getSelectionModel().addListSelectionListener(e -> inspectMatch.setEnabled(matches.getSelectedValue() != null));
			matches.addMouseListener(new MouseAdapter() {
				@Override
				public void mouseClicked(MouseEvent e) {
					if (e.getClickCount() == 2) {
						inspectSelectedMatch();
					}
				}
			});
			JScrollPane matchesScroll = new JScrollPane(matches);
			Brand.flat(matchesScroll);
			panel.add(matchesScroll, BorderLayout.CENTER);
			JPanel nav = new JPanel(new BorderLayout());
			nav.setOpaque(false);
			inspectMatch.setEnabled(false);
			inspectMatch.setFocusable(false);
			inspectMatch.addActionListener(e -> inspectSelectedMatch());
			nav.add(inspectMatch, BorderLayout.WEST);
			JPanel pager = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
			pager.setOpaque(false);
			prev.addActionListener(e -> loadMatches(page - 1));
			next.addActionListener(e -> loadMatches(page + 1));
			prev.setFocusable(false);
			next.setFocusable(false);
			pager.add(prev);
			pager.add(pageLabel);
			pager.add(next);
			nav.add(pager, BorderLayout.EAST);
			panel.add(nav, BorderLayout.SOUTH);
			matchesBusy.setVisible(false);
			prev.setEnabled(false);
			next.setEnabled(false);
			return panel;
		}

		void onInspectFile(Consumer<String> handler) {
			onInspectFile = handler;
		}

		public String homeBinaryId() {
			return homeBinaryId;
		}

		private void goHome() {
			showFile(homeBinaryId, true, homeLabel);
		}

		public void showFile(String id, boolean home, String label) {
			if (home) {
				homeBinaryId = id == null ? "" : id;
				homeLabel = label;
			}
			binaryId = id == null ? "" : id;
			boolean enabled = !binaryId.isEmpty();
			setEnabled(enabled);
			tabs.setEnabled(enabled);
			back.setContext(home || binaryId.equals(homeBinaryId) ? null
					: "Viewing another file (" + Ui.shortHash(binaryId, 16) + ")");
			if (label != null && label.contains(" · ")) {
				int cut = label.indexOf(" · ");
				title.set(label.substring(0, cut), label.substring(cut + 3), null);
			}
			else {
				title.set(label != null ? label : binaryId.isEmpty() ? "No file selected" : "File", binaryId.isEmpty() ? "" : Ui.shortHash(binaryId, 20), null);
			}
			title.setToolTipText(binaryId);
			MagicClient c = client.get();
			if (!enabled || c == null) {
				notes.setSource(null);
				tags.setSource(null);
				matchesModel.clear();
				return;
			}
			String bid = binaryId;
			notes.setSource(new Source(true, "File notes", "file-notes:" + bid, () -> List.copyOf(c.listFileNotes(bid)),
				text -> c.createFileNote(bid, text), (noteId, text) -> c.updateFileNote(bid, noteId, text),
				noteId -> c.deleteFileNote(bid, noteId)));
			tags.setSource(new Source(false, "File tags", "file-tags:" + bid, () -> List.copyOf(c.listFileTags(bid)),
				text -> c.createFileTag(bid, text), null, tagId -> c.deleteFileTag(bid, tagId)));
			tags.reload(false);
			page = 1;
			loadedMatchesKey = "";
			matchesModel.clear();
			pageLabel.setText("");
			onTab(tabs.getSelectedIndex());
		}

		public void refresh() {
			notes.reload(true);
			tags.reload(true);
			loadedMatchesKey = "";
			onTab(tabs.getSelectedIndex());
		}

		private void onTab(int index) {
			if (binaryId.isEmpty()) {
				return;
			}
			switch (index) {
				case 0 -> notes.reload(false);
				case 1 -> {
					if (!loadedMatchesKey.equals(binaryId + ":" + page)) {
						loadMatches(page);
					}
				}
				default -> {
				}
			}
		}

		private void loadMatches(int newPage) {
			MagicClient c = client.get();
			String bid = binaryId;
			if (c == null || bid.isEmpty() || newPage < 1) {
				return;
			}
			async.invalidate();
			matchesBanner.clear();
			matchesBusy.setText("Loading similar files…");
			matchesBusy.setVisible(true);
			prev.setEnabled(false);
			next.setEnabled(false);
			async.run(() -> c.listFileMatches(bid, newPage), list -> {
				if (!binaryId.equals(bid)) {
					return;
				}
				page = newPage;
				loadedMatchesKey = bid + ":" + newPage;
				matchesModel.clear();
				list.forEach(matchesModel::addElement);
				prev.setEnabled(newPage > 1);
				next.setEnabled(list.size() >= MagicClient.PAGE_SIZE);
				pageLabel.setText("Page " + newPage + (list.isEmpty() ? " · no results" : ""));
			}, e -> {
				matchesBanner.error(e.getMessage());
				prev.setEnabled(newPage > 1);
			}, () -> matchesBusy.setVisible(false));
		}

		private void inspectSelectedMatch() {
			FileMatch m = matches.getSelectedValue();
			if (m != null) {
				onInspectFile.accept(m.sha1());
			}
		}
	}

	// ======================================================================
	// Procedure tab
	// ======================================================================

	public final class ProcedureTab extends JPanel {
		private static final long serialVersionUID = 1L;
		private final BackBar back = new BackBar(this::goHome);
		private final TitleRow title = new TitleRow();
		private final JButton goTo = Brand.link("Go to");
		private final JButton rename = Brand.link("Rename");
		private final JTabbedPane tabs = new JTabbedPane();
		private final JLabel ovStatus = new JLabel();
		private final JLabel ovCounts = new JLabel();
		private final JLabel ovHash = new JLabel();
		private final DefaultListModel<String> ovApi = new DefaultListModel<>();
		private final DefaultListModel<String> ovStrings = new DefaultListModel<>();
		private final AnnotationsPanel notes = new AnnotationsPanel();
		private final TagChips tags = new TagChips();
		private final SimilarPanel similar = new SimilarPanel();
		private final ContainingFilesPanel files = new ContainingFilesPanel();
		private final AnnotationsPanel groupNotes = new AnnotationsPanel();
		private final TagChips groupTags = new TagChips();
		static final int TAB_OVERVIEW = 0, TAB_NOTES = 1, TAB_SIMILAR = 2, TAB_GROUP = 3;
		private Target target;
		private Target home;
		private Consumer<Target> onGoTo = t -> {
		};
		private Consumer<Target> onRename = t -> {
		};
		private BiConsumer<Target, SimilarProcedure> onCompare = (t, p) -> {
		};
		private Consumer<String> onInspectFile = id -> {
		};

		ProcedureTab() {
			super(new BorderLayout(0, 8));
			setOpaque(false);
			setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
			JPanel north = new JPanel();
			north.setLayout(new BoxLayout(north, BoxLayout.Y_AXIS));
			north.setOpaque(false);
			title.actions.add(goTo);
			title.actions.add(rename);
			back.setAlignmentX(LEFT_ALIGNMENT);
			title.setAlignmentX(LEFT_ALIGNMENT);
			tags.setAlignmentX(LEFT_ALIGNMENT);
			north.add(back);
			north.add(title);
			north.add(Box.createVerticalStrut(6));
			north.add(tags);
			add(north, BorderLayout.NORTH);

			Brand.tabs(tabs);
			tabs.addTab("Overview", buildOverview());
			tabs.addTab("Notes", notes);
			tabs.addTab("Similar", buildSimilar());
			tabs.addTab("Group", buildGroup());
			tabs.addChangeListener(e -> onTab(tabs.getSelectedIndex()));
			add(tabs, BorderLayout.CENTER);
			notes.onCountChanged(n -> tabs.setTitleAt(TAB_NOTES, n > 0 ? "Notes " + n : "Notes"));
			similar.onCountChanged(n -> tabs.setTitleAt(TAB_SIMILAR, n > 0 ? "Similar " + n : "Similar"));
			goTo.addActionListener(e -> {
				if (target != null) {
					onGoTo.accept(target);
				}
			});
			rename.addActionListener(e -> {
				if (target != null) {
					onRename.accept(target);
				}
			});
			setEnabled(false);
		}

		private JPanel buildOverview() {
			JPanel page = new JPanel(new BorderLayout(0, 8));
			page.setOpaque(false);
			page.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
			JPanel grid = new JPanel(new GridLayout(3, 2, 10, 4));
			grid.setOpaque(false);
			grid.add(Brand.muted("Status"));
			grid.add(ovStatus);
			grid.add(Brand.muted("Counts"));
			grid.add(ovCounts);
			grid.add(Brand.muted("Group hash"));
			ovHash.setFont(Ui.monospace(ovHash));
			grid.add(ovHash);
			if (Brand.isActive()) {
				for (JLabel l : new JLabel[] { ovStatus, ovCounts, ovHash }) {
					l.setForeground(Brand.TEXT);
				}
			}
			page.add(grid, BorderLayout.NORTH);
			JPanel lists = new JPanel(new GridLayout(1, 2, 8, 0));
			lists.setOpaque(false);
			lists.add(titled("API calls", new JList<>(ovApi)));
			lists.add(titled("Strings", new JList<>(ovStrings)));
			page.add(lists, BorderLayout.CENTER);
			return page;
		}

		private JPanel titled(String heading, JList<String> list) {
			JPanel p = new JPanel(new BorderLayout(0, 4));
			p.setOpaque(false);
			JLabel h = Ui.heading(heading);
			if (Brand.isActive()) {
				h.setForeground(Brand.TEXT);
				list.setBackground(Brand.CARD);
				list.setForeground(Brand.TEXT);
				list.setSelectionBackground(Brand.withAlpha(Brand.CYAN, 0.12));
				list.setSelectionForeground(Brand.TEXT_STRONG);
			}
			p.add(h, BorderLayout.NORTH);
			list.setFont(Ui.monospace(list));
			JScrollPane scroll = new JScrollPane(list);
			Brand.flat(scroll);
			p.add(scroll, BorderLayout.CENTER);
			return p;
		}

		private JPanel buildSimilar() {
			JPanel page = new JPanel(new BorderLayout());
			page.setOpaque(false);
			page.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
			JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, similar, files);
			split.setResizeWeight(0.65);
			split.setBorder(null);
			split.setOpaque(false);
			split.setDividerSize(10);
			if (Brand.isActive()) {
				split.putClientProperty("FlatLaf.style", "background: #1D1030; gripColor: #1D1030; oneTouchArrowColor: #1D1030");
			}
			page.add(split, BorderLayout.CENTER);
			similar.onInspect(this::inspectSimilar);
			similar.onCompare(p -> {
				if (target != null) {
					onCompare.accept(target, p);
				}
			});
			similar.onJump(p -> onGoTo.accept(new Target(p.binaryId(), p.startEa(), "", "", true, null)));
			files.onInspect(id -> onInspectFile.accept(id));
			return page;
		}

		private JPanel buildGroup() {
			JPanel page = new JPanel(new BorderLayout(0, 8));
			page.setOpaque(false);
			page.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
			JPanel north = new JPanel();
			north.setLayout(new BoxLayout(north, BoxLayout.Y_AXIS));
			north.setOpaque(false);
			JLabel hint = Brand.hint("<html>Procedure-group annotations are shared by every file containing this procedure.</html>");
			JPanel tagRow = new JPanel(new BorderLayout(8, 0));
			tagRow.setOpaque(false);
			tagRow.add(Brand.muted("Group tags"), BorderLayout.WEST);
			tagRow.add(groupTags, BorderLayout.CENTER);
			hint.setAlignmentX(LEFT_ALIGNMENT);
			tagRow.setAlignmentX(LEFT_ALIGNMENT);
			north.add(hint);
			north.add(Box.createVerticalStrut(8));
			north.add(tagRow);
			page.add(north, BorderLayout.NORTH);
			page.add(groupNotes, BorderLayout.CENTER);
			return page;
		}

		public void onGoTo(Consumer<Target> h) {
			onGoTo = h;
		}

		public void onRename(Consumer<Target> h) {
			onRename = h;
		}

		public void onCompare(BiConsumer<Target, SimilarProcedure> h) {
			onCompare = h;
		}

		void onInspectFile(Consumer<String> h) {
			onInspectFile = h;
		}

		public Target currentTarget() {
			return target;
		}

		private void goHome() {
			showProcedure(home, true);
		}

		public void showProcedure(Target t, boolean isHome) {
			if (isHome) {
				home = t;
			}
			target = t;
			setEnabled(t != null);
			tabs.setEnabled(t != null);
			if (t == null) {
				title.set("No procedure selected", "", null);
				back.setContext(null);
				notes.setSource(null);
				tags.setSource(null);
				groupNotes.setSource(null);
				groupTags.setSource(null);
				similar.setLoader("", "", null);
				files.setLoader("", "", null);
				fillOverview(null);
				return;
			}
			back.setContext(isHome || t.equals(home) ? null
					: "Viewing a procedure from another file (" + Ui.shortHash(t.binaryId(), 16) + ")");
			setTitle(t);
			goTo.setVisible(t.local());
			rename.setVisible(t.local());
			tabs.setEnabledAt(TAB_OVERVIEW, t.row() != null);
			tabs.setEnabledAt(TAB_SIMILAR, t.local());
			tabs.setEnabledAt(TAB_GROUP, !t.hardHash().isBlank());
			fillOverview(t.row());

			MagicClient c = client.get();
			if (c == null) {
				return;
			}
			String bid = t.binaryId();
			String rva = t.rva();
			String hh = t.hardHash();
			notes.setSource(new Source(true, "Procedure notes", "proc-notes:" + t.key(),
				() -> List.copyOf(c.listProcedureNotes(bid, rva)), text -> c.createProcedureNote(bid, rva, text),
				(id, text) -> c.updateProcedureNote(bid, rva, id, text), id -> c.deleteProcedureNote(bid, rva, id)));
			tags.setSource(new Source(false, "Procedure tags", "proc-tags:" + t.key(),
				() -> List.copyOf(c.listProcedureTags(bid, rva)), text -> c.createProcedureTag(bid, rva, text), null,
				id -> c.deleteProcedureTag(bid, rva, id)));
			tags.reload(false);
			if (!hh.isBlank()) {
				groupNotes.setSource(new Source(true, "Group notes", "group-notes:" + hh,
					() -> List.copyOf(c.listGroupNotes(hh)), text -> c.createGroupNote(hh, text),
					(id, text) -> c.updateGroupNote(hh, id, text), id -> c.deleteGroupNote(hh, id)));
				groupTags.setSource(new Source(false, "Group tags", "group-tags:" + hh,
					() -> List.copyOf(c.listGroupTags(hh)), text -> c.createGroupTag(hh, text), null,
					id -> c.deleteGroupTag(hh, id)));
				files.setLoader("files:" + hh, bid, () -> c.listGroupFiles(hh));
			}
			else {
				groupNotes.setSource(null);
				groupTags.setSource(null);
				files.setLoader("", bid, null);
			}
			if (t.local()) {
				similar.setLoader("similar:" + t.key(), bid, () -> c.listSimilarProcedures(bid, rva));
			}
			else {
				similar.setLoader("", bid, null);
			}
			if (!tabs.isEnabledAt(tabs.getSelectedIndex())) {
				tabs.setSelectedIndex(TAB_NOTES);
			}
			onTab(tabs.getSelectedIndex());
		}

		private void setTitle(Target t) {
			boolean named = t.name() != null && !t.name().isBlank();
			title.set(named ? t.name() : t.rva(), named ? t.rva() : "",
				t.local() ? null : "· remote file " + Ui.shortHash(t.binaryId(), 12));
			title.setToolTipText(t.title() + "\nfile " + t.binaryId());
		}

		public void updateName(String name) {
			if (target == null) {
				return;
			}
			target = target.withName(name);
			if (home != null && home.key().equals(target.key())) {
				home = target;
			}
			setTitle(target);
		}

		public void refresh() {
			notes.reload(true);
			tags.reload(true);
			groupNotes.reload(true);
			groupTags.reload(true);
			similar.reload(true);
			files.reload(true);
		}

		private void fillOverview(ProcedureRow row) {
			ovApi.clear();
			ovStrings.clear();
			if (row == null) {
				ovStatus.setText("");
				ovCounts.setText("");
				ovHash.setText("");
				return;
			}
			ovStatus.setText(row.status().isBlank() ? "-" : row.status());
			ovCounts.setText(row.blockCount() + " blocks · " + row.codeCount() + " instructions · seen in " +
				String.format("%,d", row.occurrenceCount()) + " files");
			ovHash.setText(row.hardHash().isBlank() ? "-" : row.hardHash());
			(row.apiCalls().isEmpty() ? List.of("(none)") : row.apiCalls()).forEach(ovApi::addElement);
			(row.strings().isEmpty() ? List.of("(none)") : row.strings()).forEach(ovStrings::addElement);
		}

		private void onTab(int index) {
			if (target == null) {
				return;
			}
			switch (index) {
				case TAB_NOTES -> notes.reload(false);
				case TAB_SIMILAR -> {
					similar.reload(false);
					files.reload(false);
				}
				case TAB_GROUP -> {
					groupNotes.reload(false);
					groupTags.reload(false);
				}
				default -> {
				}
			}
		}

		private void inspectSimilar(SimilarProcedure p) {
			if (target == null) {
				return;
			}
			boolean local = p.binaryId().equals(target.binaryId());
			showProcedure(new Target(p.binaryId(), p.startEa(), "", "", local, null), false);
		}
	}
}
