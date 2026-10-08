package com.unknowncyber.ghidra.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;

import com.unknowncyber.ghidra.api.ApiError;
import com.unknowncyber.ghidra.model.Note;
import com.unknowncyber.ghidra.model.Tag;

import docking.widgets.OptionDialog;

/**
 * Notes or tags for one target with inline add / edit / delete.
 *
 * <p>The same panel serves file, procedure and procedure-group annotations; the caller supplies a
 * {@link Source} describing how to load and mutate the list.
 */
public final class AnnotationsPanel extends JPanel {

	private static final long serialVersionUID = 1L;

	@FunctionalInterface
	public interface Creator {
		Object create(String text) throws ApiError;
	}

	@FunctionalInterface
	public interface Updater {
		void update(String id, String text) throws ApiError;
	}

	@FunctionalInterface
	public interface Deleter {
		void delete(String id) throws ApiError;
	}

	/** How to load and change the list for one target. */
	public record Source(boolean notes, String title, String key, Callable<List<?>> loader, Creator creator,
			Updater updater, Deleter deleter) {
	}

	private final Async async = new Async();
	private final DefaultListModel<Object> model = new DefaultListModel<>();
	private final JList<Object> list = new JList<>(model);
	private final JLabel title = Ui.heading("");
	private final JLabel count = Brand.hint("");
	private final JButton add = Brand.secondary("Add", null);
	private final JButton edit = Brand.secondary("Edit", null);
	private final JButton delete = Brand.secondary("Delete", null);
	private final JButton refresh = Brand.secondary("⟳", "Reload");
	private final JLabel empty = Brand.muted("Nothing here yet.");
	private final JLabel busy = Brand.hint("");
	private final Banner banner = new Banner();
	private Source source;
	private String loadedKey;
	private IntConsumer countListener = n -> {
	};

	public AnnotationsPanel() {
		super(new BorderLayout(0, 6));
		setOpaque(false);
		setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
		JPanel head = new JPanel(new BorderLayout(6, 0));
		head.setOpaque(false);
		JPanel titles = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
		titles.setOpaque(false);
		if (Brand.isActive()) {
			title.setForeground(Brand.TEXT);
		}
		titles.add(title);
		titles.add(count);
		head.add(titles, BorderLayout.WEST);
		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		buttons.setOpaque(false);
		for (JButton b : new JButton[] { add, edit, delete, refresh }) {
			b.setFocusable(false);
			buttons.add(b);
		}
		head.add(buttons, BorderLayout.EAST);

		JPanel north = new JPanel();
		north.setLayout(new BoxLayout(north, BoxLayout.Y_AXIS));
		north.setOpaque(false);
		head.setAlignmentX(LEFT_ALIGNMENT);
		banner.setAlignmentX(LEFT_ALIGNMENT);
		busy.setAlignmentX(LEFT_ALIGNMENT);
		north.add(head);
		north.add(banner);
		north.add(busy);
		add(north, BorderLayout.NORTH);

		list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		list.setCellRenderer(new Renderer());
		list.getSelectionModel().addListSelectionListener(e -> updateButtons());
		list.addMouseListener(new MouseAdapter() {
			@Override
			public void mouseClicked(MouseEvent e) {
				if (e.getClickCount() == 2) {
					onEdit();
				}
			}
		});
		list.getInputMap().put(KeyStroke.getKeyStroke("DELETE"), "uc-delete");
		list.getActionMap().put("uc-delete", new javax.swing.AbstractAction() {
			private static final long serialVersionUID = 1L;

			@Override
			public void actionPerformed(java.awt.event.ActionEvent e) {
				onDelete();
			}
		});
		JScrollPane scroll = new JScrollPane(list);
		Brand.flat(scroll);
		if (Brand.isActive()) {
			list.setBackground(Brand.CARD);
			list.setSelectionBackground(Brand.withAlpha(Brand.CYAN, 0.12));
			list.setSelectionForeground(Brand.TEXT_STRONG);
			list.setFixedCellHeight(-1);
		}
		add(scroll, BorderLayout.CENTER);
		empty.setHorizontalAlignment(SwingConstants.CENTER);
		add(empty, BorderLayout.SOUTH);

		add.addActionListener(e -> onAdd());
		edit.addActionListener(e -> onEdit());
		delete.addActionListener(e -> onDelete());
		refresh.addActionListener(e -> reload(true));
		busy.setVisible(false);
		setSource(null);
	}

	public void onCountChanged(IntConsumer listener) {
		countListener = listener;
	}

	// ---------------------------------------------------------------- public API

	public void setSource(Source newSource) {
		source = newSource;
		async.invalidate();
		busy.setVisible(false);
		banner.clear();
		if (newSource == null || !newSource.key().equals(loadedKey)) {
			setItems(List.of());
			loadedKey = null;
		}
		title.setText(newSource == null ? "" : newSource.title());
		updateButtons();
		setEnabledRecursively(this, newSource != null);
	}

	public void reload(boolean force) {
		Source s = source;
		if (s == null || (!force && s.key().equals(loadedKey))) {
			return;
		}
		async.invalidate();
		banner.clear();
		setBusy("Loading " + s.title().toLowerCase() + "…");
		async.run(s.loader(), items -> {
			if (source != s) {
				return;
			}
			loadedKey = s.key();
			setItems(items);
		}, e -> banner.error(e.getMessage()), () -> setBusy(null));
	}

	public List<Object> items() {
		List<Object> out = new ArrayList<>();
		for (int i = 0; i < model.size(); i++) {
			out.add(model.get(i));
		}
		return out;
	}

	// ---------------------------------------------------------------- internals

	private void setBusy(String text) {
		busy.setText(text == null ? "" : text);
		busy.setVisible(text != null);
	}

	private void setItems(List<?> items) {
		model.clear();
		for (Object o : items) {
			model.addElement(o);
		}
		count.setText(items.isEmpty() ? "" : "(" + items.size() + ")");
		empty.setVisible(items.isEmpty() && source != null);
		countListener.accept(items.size());
		updateButtons();
	}

	private Object selected() {
		return list.getSelectedValue();
	}

	private void updateButtons() {
		Object sel = selected();
		add.setVisible(source != null && source.creator() != null);
		edit.setVisible(source != null && source.updater() != null);
		delete.setVisible(source != null && source.deleter() != null);
		edit.setEnabled(sel != null);
		delete.setEnabled(sel != null);
		if (source != null) {
			add.setText(source.notes() ? "Add note" : "Add tag");
		}
	}

	private void mutate(Callable<Object> work, Consumer<Object> after, String busyText) {
		banner.clear();
		setBusy(busyText);
		setEnabledRecursively(this, false);
		async.run(work, after, e -> banner.error(e.getMessage()), () -> {
			setEnabledRecursively(this, true);
			updateButtons();
			setBusy(null);
		});
	}

	private void onAdd() {
		Source s = source;
		if (s == null || s.creator() == null) {
			return;
		}
		String text = s.notes() ? TextEditorDialog.ask(this, "New note", "", true, "Write a note…")
				: TextEditorDialog.ask(this, "New tag", "", false, "Tag name");
		if (text == null || text.isBlank()) {
			return;
		}
		mutate(() -> s.creator().create(text), item -> {
			model.addElement(item);
			count.setText("(" + model.size() + ")");
			empty.setVisible(false);
			countListener.accept(model.size());
			list.setSelectedIndex(model.size() - 1);
		}, "Saving…");
	}

	private void onEdit() {
		Source s = source;
		Object sel = selected();
		if (s == null || s.updater() == null || !(sel instanceof Note note)) {
			return;
		}
		String text = TextEditorDialog.ask(this, "Edit note", note.text(), true, null);
		if (text == null || text.equals(note.text())) {
			return;
		}
		int index = list.getSelectedIndex();
		mutate(() -> {
			s.updater().update(note.id(), text);
			return null;
		}, ignored -> {
			model.set(index, note.withText(text));
		}, "Saving…");
	}

	private void onDelete() {
		Source s = source;
		Object sel = selected();
		if (s == null || s.deleter() == null || sel == null) {
			return;
		}
		String id = sel instanceof Note n ? n.id() : sel instanceof Tag t ? t.id() : null;
		if (id == null) {
			return;
		}
		String label = sel.toString();
		if (label.length() > 80) {
			label = label.substring(0, 77) + "…";
		}
		int answer = OptionDialog.showOptionDialogWithCancelAsDefaultButton(this, "Delete",
			"Delete this " + (s.notes() ? "note" : "tag") + "?\n\n" + label, "Delete", OptionDialog.WARNING_MESSAGE);
		if (answer != OptionDialog.OPTION_ONE) {
			return;
		}
		int index = list.getSelectedIndex();
		mutate(() -> {
			s.deleter().delete(id);
			return null;
		}, ignored -> {
			if (index >= 0 && index < model.size()) {
				model.remove(index);
			}
			count.setText(model.isEmpty() ? "" : "(" + model.size() + ")");
			empty.setVisible(model.isEmpty());
			countListener.accept(model.size());
		}, "Deleting…");
	}

	private static void setEnabledRecursively(Component c, boolean enabled) {
		c.setEnabled(enabled);
		if (c instanceof java.awt.Container container) {
			for (Component child : container.getComponents()) {
				setEnabledRecursively(child, enabled);
			}
		}
	}

	/** Renders notes as cards ("text" over "user · time") and tags as chips. */
	private static final class Renderer extends DefaultListCellRenderer {
		private static final long serialVersionUID = 1L;
		private boolean selected;

		@Override
		public Component getListCellRendererComponent(JList<?> l, Object value, int index, boolean isSelected,
				boolean cellHasFocus) {
			JLabel label = (JLabel) super.getListCellRendererComponent(l, value, index, isSelected, false);
			selected = isSelected;
			label.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
			String metaColor = Brand.isActive() ? "#9D93B0" : "gray";
			String textColor = Brand.isActive() ? (isSelected ? "#FFFFFF" : "#E4E0EC") : null;
			String open = textColor == null ? "" : "<span style='color:" + textColor + "'>";
			String shut = textColor == null ? "" : "</span>";
			if (value instanceof Note n) {
				String meta = meta(n.username(), n.createTime());
				label.setText("<html><div style='width:400px'>" + open + esc(n.text()) + shut +
					(meta.isEmpty() ? "" : "<br><span style='color:" + metaColor + ";font-size:90%'>" + esc(meta) + "</span>") +
					"</div></html>");
			}
			else if (value instanceof Tag t) {
				String meta = meta(t.username(), t.createTime());
				label.setText("<html>" + open + "<b>" + esc(t.name()) + "</b>" + shut +
					(meta.isEmpty() ? "" : "&nbsp;&nbsp;<span style='color:" + metaColor + ";font-size:90%'>" + esc(meta) + "</span>") +
					"</html>");
			}
			if (Brand.isActive()) {
				label.setOpaque(false);
			}
			return label;
		}

		@Override
		protected void paintComponent(java.awt.Graphics g) {
			if (Brand.isActive()) {
				java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
				g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
				g2.setColor(selected ? Brand.withAlpha(Brand.CYAN, 0.12) : Brand.INK);
				g2.fillRoundRect(0, 1, getWidth() - 1, getHeight() - 3, Brand.RADIUS, Brand.RADIUS);
				g2.dispose();
			}
			super.paintComponent(g);
		}

		private static String meta(String user, String time) {
			StringBuilder sb = new StringBuilder();
			if (user != null && !user.isBlank()) {
				sb.append(user);
			}
			if (time != null && !time.isBlank()) {
				if (sb.length() > 0) {
					sb.append(" · ");
				}
				sb.append(time);
			}
			return sb.toString();
		}

		private static String esc(String s) {
			return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>");
		}
	}
}
