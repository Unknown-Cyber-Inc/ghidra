package com.unknowncyber.ghidra.ui;

import java.awt.BorderLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.IntConsumer;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;

import com.unknowncyber.ghidra.model.Tag;
import com.unknowncyber.ghidra.ui.AnnotationsPanel.Source;

import docking.widgets.OptionDialog;

/**
 * Wrapping row of tag chips with a trailing "+ tag" chip (design 1b). Right-click a chip to remove it.
 * Driven by the same {@link Source} as {@link AnnotationsPanel}, so it serves file, procedure and group tags.
 */
public final class TagChips extends JPanel {

	private static final long serialVersionUID = 1L;

	private final Async async = new Async();
	private final JPanel flow = new JPanel(new Brand.WrapLayout(6, 4));
	private final JButton add = Brand.addTagChip();
	private final JLabel empty = Brand.hint("No tags");
	private final JLabel busy = Brand.hint("");
	private final Banner banner = new Banner();
	private final List<Tag> items = new ArrayList<>();
	private Source source;
	private String loadedKey;
	private IntConsumer countListener = n -> {
	};

	public TagChips() {
		super(new BorderLayout(0, 4));
		setOpaque(false);
		flow.setOpaque(false);
		add(flow, BorderLayout.CENTER);
		JPanel south = new JPanel(new BorderLayout());
		south.setOpaque(false);
		south.add(banner, BorderLayout.NORTH);
		south.add(busy, BorderLayout.SOUTH);
		add(south, BorderLayout.SOUTH);
		busy.setVisible(false);
		add.addActionListener(e -> onAdd());
		setSource(null);
	}

	public void onCountChanged(IntConsumer listener) {
		countListener = listener;
	}

	public void setSource(Source newSource) {
		source = newSource;
		async.invalidate();
		busy.setVisible(false);
		banner.clear();
		if (newSource == null || !newSource.key().equals(loadedKey)) {
			items.clear();
			loadedKey = null;
		}
		render();
		setEnabled(newSource != null);
		add.setEnabled(newSource != null);
	}

	public void reload(boolean force) {
		Source s = source;
		if (s == null || (!force && s.key().equals(loadedKey))) {
			return;
		}
		async.invalidate();
		banner.clear();
		busy.setText("Loading " + s.title().toLowerCase() + "…");
		busy.setVisible(true);
		async.run(s.loader(), loaded -> {
			if (source != s) {
				return;
			}
			loadedKey = s.key();
			items.clear();
			for (Object o : loaded) {
				if (o instanceof Tag t) {
					items.add(t);
				}
			}
			render();
		}, e -> banner.error(e.getMessage()), () -> busy.setVisible(false));
	}

	public boolean isLoaded() {
		return source != null && source.key().equals(loadedKey);
	}

	public List<Tag> items() {
		return List.copyOf(items);
	}

	// ---------------------------------------------------------------- internals

	private void render() {
		flow.removeAll();
		for (Tag tag : items) {
			Brand.Chip chip = Brand.Chip.tag(tag.name());
			String meta = (tag.username() == null ? "" : tag.username()) +
				(tag.createTime() == null || tag.createTime().isBlank() ? "" : " · " + tag.createTime());
			chip.setToolTipText(meta.isBlank() ? "Right-click to remove" : meta.strip());
			chip.addMouseListener(new MouseAdapter() {
				@Override
				public void mousePressed(MouseEvent e) {
					maybePopup(e, tag);
				}

				@Override
				public void mouseReleased(MouseEvent e) {
					maybePopup(e, tag);
				}
			});
			flow.add(chip);
		}
		if (items.isEmpty() && isLoaded()) {
			flow.add(empty);
		}
		if (source != null && source.creator() != null) {
			flow.add(add);
		}
		flow.revalidate();
		flow.repaint();
		revalidate();
		repaint();
		countListener.accept(items.size());
	}

	private void maybePopup(MouseEvent e, Tag tag) {
		if (!e.isPopupTrigger() || source == null) {
			return;
		}
		JPopupMenu menu = new JPopupMenu();
		if (source.deleter() != null) {
			JMenuItem remove = new JMenuItem("Remove tag");
			remove.addActionListener(a -> onDelete(tag));
			menu.add(remove);
		}
		JMenuItem copy = new JMenuItem("Copy");
		copy.addActionListener(a -> Ui.copyToClipboard(tag.name()));
		menu.add(copy);
		menu.show(e.getComponent(), e.getX(), e.getY());
	}

	private void mutate(Callable<Object> work, Runnable after, String busyText) {
		banner.clear();
		busy.setText(busyText);
		busy.setVisible(true);
		add.setEnabled(false);
		async.run(work, ignored -> after.run(), e -> banner.error(e.getMessage()), () -> {
			add.setEnabled(source != null);
			busy.setVisible(false);
		});
	}

	/** Create a tag without the dialog (tests / programmatic use). */
	public void create(String text) {
		Source s = source;
		if (s == null || s.creator() == null || text == null || text.isBlank()) {
			return;
		}
		final Object[] created = new Object[1];
		mutate(() -> {
			created[0] = s.creator().create(text);
			return created[0];
		}, () -> {
			if (created[0] instanceof Tag t) {
				items.add(t);
			}
			render();
		}, "Saving…");
	}

	private void onAdd() {
		Source s = source;
		if (s == null || s.creator() == null) {
			return;
		}
		String text = TextEditorDialog.ask(this, "New tag", "", false, "Tag name");
		if (text != null && !text.isBlank()) {
			create(text);
		}
	}

	private void onDelete(Tag tag) {
		Source s = source;
		if (s == null || s.deleter() == null) {
			return;
		}
		int answer = OptionDialog.showOptionDialogWithCancelAsDefaultButton(this, "Delete", "Delete this tag?\n\n" + tag.name(),
			"Delete", OptionDialog.WARNING_MESSAGE);
		if (answer != OptionDialog.OPTION_ONE) {
			return;
		}
		mutate(() -> {
			s.deleter().delete(tag.id());
			return null;
		}, () -> {
			items.removeIf(t -> t.id().equals(tag.id()));
			render();
		}, "Deleting…");
	}
}
