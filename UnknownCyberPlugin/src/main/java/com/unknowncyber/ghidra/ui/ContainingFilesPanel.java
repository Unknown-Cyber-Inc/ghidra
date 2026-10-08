package com.unknowncyber.ghidra.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;

import com.unknowncyber.ghidra.model.ContainingFile;

/** Files that contain the inspected procedure group. */
public final class ContainingFilesPanel extends JPanel {

	private static final long serialVersionUID = 1L;

	private final Async async = new Async();
	private final DefaultListModel<ContainingFile> model = new DefaultListModel<>();
	private final JList<ContainingFile> list = new JList<>(model);
	private final JLabel count = Brand.hint("");
	private final JLabel busy = Brand.hint("");
	private final Banner banner = new Banner();
	private final JButton inspect = Brand.secondary("Inspect file", null);
	private final JButton refresh = Brand.secondary("⟳", "Reload");
	private Callable<List<ContainingFile>> loader;
	private String key = "";
	private String loadedKey;
	private String currentBinary = "";
	private Consumer<String> onInspect = id -> {
	};

	public ContainingFilesPanel() {
		super(new BorderLayout(0, 6));
		setOpaque(false);
		JPanel head = new JPanel(new BorderLayout());
		head.setOpaque(false);
		JPanel titles = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
		titles.setOpaque(false);
		JLabel heading = Ui.heading("Files containing this procedure group");
		if (Brand.isActive()) {
			heading.setForeground(Brand.TEXT);
		}
		titles.add(heading);
		titles.add(count);
		head.add(titles, BorderLayout.WEST);
		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
		buttons.setOpaque(false);
		inspect.setFocusable(false);
		buttons.add(inspect);
		buttons.add(refresh);
		head.add(buttons, BorderLayout.EAST);
		JPanel north = new JPanel(new BorderLayout());
		north.setOpaque(false);
		north.add(head, BorderLayout.NORTH);
		north.add(banner, BorderLayout.CENTER);
		north.add(busy, BorderLayout.SOUTH);
		add(north, BorderLayout.NORTH);

		list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		list.setCellRenderer(new DefaultListCellRenderer() {
			private static final long serialVersionUID = 1L;

			@Override
			public Component getListCellRendererComponent(JList<?> l, Object value, int index, boolean isSelected,
					boolean cellHasFocus) {
				JLabel label = (JLabel) super.getListCellRendererComponent(l, value, index, isSelected, cellHasFocus);
				if (value instanceof ContainingFile f) {
					label.setText(f.sha1().equals(currentBinary) ? "This file  (" + f.label() + ")" : f.label());
					label.setToolTipText(f.sha1());
				}
				return label;
			}
		});
		list.getSelectionModel().addListSelectionListener(e -> inspect.setEnabled(list.getSelectedValue() != null));
		list.addMouseListener(new MouseAdapter() {
			@Override
			public void mouseClicked(MouseEvent e) {
				if (e.getClickCount() == 2) {
					fire();
				}
			}
		});
		JScrollPane scroll = new JScrollPane(list);
		Brand.flat(scroll);
		list.setFixedCellHeight(Brand.ROW_HEIGHT);
		if (Brand.isActive()) {
			list.setBackground(Brand.CARD);
			list.setForeground(Brand.TEXT);
			list.setSelectionBackground(Brand.withAlpha(Brand.CYAN, 0.12));
			list.setSelectionForeground(Brand.TEXT_STRONG);
		}
		add(scroll, BorderLayout.CENTER);
		inspect.setEnabled(false);
		inspect.addActionListener(e -> fire());
		refresh.addActionListener(e -> reload(true));
		busy.setVisible(false);
	}

	public void onInspect(Consumer<String> handler) {
		onInspect = handler;
	}

	public void setLoader(String newKey, String binaryId, Callable<List<ContainingFile>> newLoader) {
		async.invalidate();
		busy.setVisible(false);
		banner.clear();
		loader = newLoader;
		currentBinary = binaryId == null ? "" : binaryId;
		if (!newKey.equals(loadedKey)) {
			model.clear();
			count.setText("");
			loadedKey = null;
		}
		key = newKey;
		setEnabled(newLoader != null);
	}

	public void reload(boolean force) {
		Callable<List<ContainingFile>> l = loader;
		if (l == null || (!force && key.equals(loadedKey))) {
			return;
		}
		async.invalidate();
		banner.clear();
		busy.setText("Loading files…");
		busy.setVisible(true);
		String k = key;
		async.run(l, files -> {
			if (loader != l) {
				return;
			}
			loadedKey = k;
			model.clear();
			files.forEach(model::addElement);
			count.setText(files.isEmpty() ? "(none)" : "(" + files.size() + ")");
		}, e -> banner.error(e.getMessage()), () -> busy.setVisible(false));
	}

	private void fire() {
		ContainingFile f = list.getSelectedValue();
		if (f != null) {
			onInspect.accept(f.sha1());
		}
	}
}
