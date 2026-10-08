package com.unknowncyber.ghidra.ui;

import java.awt.BorderLayout;
import java.awt.Component;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.JTextComponent;

import docking.DialogComponentProvider;
import docking.DockingWindowManager;

/** Modal editor for notes (multi-line) and names/tags (single line). */
public final class TextEditorDialog extends DialogComponentProvider {

	private final JTextComponent editor;
	private String result;

	private TextEditorDialog(String title, String initial, boolean multiline, String placeholder) {
		super(title, true, true, true, false);
		JPanel panel = new JPanel(new BorderLayout());
		panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
		if (multiline) {
			JTextArea area = new JTextArea(initial == null ? "" : initial, 10, 50);
			Brand.field(area);
			if (Brand.isActive()) {
				area.setBackground(Brand.FIELD);
				area.setForeground(Brand.TEXT);
				area.setCaretColor(Brand.TEXT);
			}
			area.setLineWrap(true);
			area.setWrapStyleWord(true);
			editor = area;
			panel.add(new JScrollPane(area), BorderLayout.CENTER);
		}
		else {
			JTextField field = new JTextField(initial == null ? "" : initial, 40);
			Brand.field(field);
			field.addActionListener(e -> okCallback());
			editor = field;
			panel.add(field, BorderLayout.CENTER);
		}
		if (placeholder != null && !placeholder.isBlank()) {
			panel.add(Ui.muted(placeholder), BorderLayout.SOUTH);
		}
		addWorkPanel(panel);
		addOKButton();
		addCancelButton();
		setOkButtonText("Save");
		editor.getDocument().addDocumentListener(new DocumentListener() {
			@Override
			public void insertUpdate(DocumentEvent e) {
				update();
			}

			@Override
			public void removeUpdate(DocumentEvent e) {
				update();
			}

			@Override
			public void changedUpdate(DocumentEvent e) {
				update();
			}
		});
		update();
		setFocusComponent(editor);
		if (initial != null && !initial.isEmpty()) {
			editor.selectAll();
		}
	}

	private void update() {
		setOkEnabled(!editor.getText().isBlank());
	}

	@Override
	protected void okCallback() {
		if (editor.getText().isBlank()) {
			return;
		}
		result = editor.getText().strip();
		close();
	}

	@Override
	protected void cancelCallback() {
		result = null;
		close();
	}

	/** @return the entered text, or null when cancelled. */
	public static String ask(Component parent, String title, String initial, boolean multiline, String placeholder) {
		TextEditorDialog dialog = new TextEditorDialog(title, initial, multiline, placeholder);
		DockingWindowManager.showDialog(parent, dialog);
		return dialog.result;
	}
}
