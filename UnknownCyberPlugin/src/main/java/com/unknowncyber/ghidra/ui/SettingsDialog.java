package com.unknowncyber.ghidra.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;

import com.unknowncyber.ghidra.api.MagicClient;
import com.unknowncyber.ghidra.config.PluginSettings;

import docking.DialogComponentProvider;
import docking.DockingWindowManager;
import ghidra.util.MessageType;

/** Host, API key, TLS and behaviour settings with a "Test connection" button. */
public final class SettingsDialog extends DialogComponentProvider {

	private final PluginSettings original;
	private final Async async = new Async();
	private final JTextField host = new JTextField(36);
	private final JPasswordField key = new JPasswordField(36);
	private final JCheckBox reveal = new JCheckBox("Show");
	private final JCheckBox verifyTls = new JCheckBox("Verify TLS certificates (recommended)");
	private final JTextField caBundle = new JTextField(30);
	private final JTextField dashboard = new JTextField(36);
	private final JSpinner poll = new JSpinner(new SpinnerNumberModel(20, 5, 600, 5));
	private final javax.swing.JComboBox<String> appearance = new javax.swing.JComboBox<>(
		new String[] { "Unknown Cyber brand (ink cards)", "Match the Ghidra theme", "Plain Ghidra widgets" });
	private static final String[] APPEARANCE_VALUES = { "brand", "auto", "plain" };
	private final JButton test = Brand.outline("Test connection");
	private PluginSettings saved;

	private SettingsDialog(PluginSettings settings) {
		super("Unknown Cyber settings", true, true, true, false);
		this.original = settings;
		host.setText(settings.getApiHost());
		key.setText(settings.getApiKey());
		verifyTls.setSelected(settings.isVerifyTls());
		caBundle.setText(settings.getCaBundle());
		dashboard.setText(settings.getDashboardUrl());
		poll.setValue(settings.getPollSeconds());
		for (int i = 0; i < APPEARANCE_VALUES.length; i++) {
			if (APPEARANCE_VALUES[i].equals(settings.getAppearance())) {
				appearance.setSelectedIndex(i);
			}
		}
		appearance.setToolTipText("Takes effect the next time the panel is opened.");

		JPanel form = new JPanel(new GridBagLayout());
		form.setBorder(BorderFactory.createEmptyBorder(8, 12, 6, 12));
		if (Brand.isActive()) {
			form.setBackground(Brand.INK);
		}
		for (JTextField f : new JTextField[] { host, key, caBundle, dashboard }) {
			Brand.field(f);
		}
		Brand.checkbox(verifyTls);
		Brand.checkbox(reveal);
		int row = 0;
		row = addSection(form, row, "Connection");
		row = addRow(form, row, "API host", host);
		JPanel keyRow = new JPanel(new BorderLayout(6, 0));
		keyRow.setOpaque(false);
		keyRow.add(key, BorderLayout.CENTER);
		keyRow.add(reveal, BorderLayout.EAST);
		reveal.addActionListener(e -> key.setEchoChar(reveal.isSelected() ? (char) 0 : '•'));
		row = addRow(form, row, "API key", keyRow);
		String storageNote;
		if (settings.isApiKeyFromEnvironment()) {
			storageNote = "The key comes from the " + PluginSettings.ENV_KEY + " environment variable and cannot be changed here.";
			key.setEnabled(false);
			reveal.setEnabled(false);
		}
		else if (PluginSettings.keyFileIsProtected()) {
			storageNote = "Stored with owner-only permissions in " + PluginSettings.keyFile();
		}
		else {
			storageNote = "Stored in " + PluginSettings.keyFile() + ". This file system cannot restrict permissions; prefer the " +
				PluginSettings.ENV_KEY + " environment variable.";
		}
		JLabel note = Brand.hint("<html><div style='width:360px'>🔒 " + storageNote + "</div></html>");
		row = addRow(form, row, "", note);
		row = addRow(form, row, "Security", verifyTls);
		JPanel caRow = new JPanel(new BorderLayout(6, 0));
		caRow.setOpaque(false);
		caRow.add(caBundle, BorderLayout.CENTER);
		JButton browse = Brand.secondary("Browse…", null);
		browse.addActionListener(e -> browseCa());
		caRow.add(browse, BorderLayout.EAST);
		caBundle.setToolTipText("Optional PEM bundle for a self-hosted certificate authority");
		row = addRow(form, row, "CA bundle", caRow);
		dashboard.setToolTipText("Leave empty to derive the dashboard address from the API host");
		row = addRow(form, row, "Dashboard URL", dashboard);
		row = addSection(form, row, "Behaviour");
		row = addRow(form, row, "Poll interval (s)", poll);
		row = addRow(form, row, "Appearance", appearance);

		addWorkPanel(form);
		test.addActionListener(e -> testConnection());
		addButton(test);
		addOKButton();
		addCancelButton();
		setOkButtonText("Save");
		verifyTls.addActionListener(e -> warnInsecure());
		warnInsecure();
	}

	private static int addSection(JPanel form, int row, String title) {
		GridBagConstraints c = new GridBagConstraints();
		c.gridy = row;
		c.gridx = 0;
		c.gridwidth = 2;
		c.insets = new Insets(row == 0 ? 0 : 8, 4, 2, 4);
		c.anchor = GridBagConstraints.WEST;
		form.add(Brand.section(title), c);
		return row + 1;
	}

	private static int addRow(JPanel form, int row, String label, Component field) {
		GridBagConstraints c = new GridBagConstraints();
		c.gridy = row;
		c.insets = new Insets(4, 4, 4, 4);
		c.anchor = GridBagConstraints.EAST;
		c.gridx = 0;
		JLabel l = new JLabel(label);
		if (Brand.isActive()) {
			l.setForeground(Brand.CHIP_TEXT);
		}
		form.add(l, c);
		c.anchor = GridBagConstraints.WEST;
		c.gridx = 1;
		c.weightx = 1;
		c.fill = GridBagConstraints.HORIZONTAL;
		form.add(field, c);
		return row + 1;
	}

	private void browseCa() {
		JFileChooser chooser = new JFileChooser();
		chooser.setDialogTitle("Select CA bundle (PEM)");
		if (chooser.showOpenDialog(getComponent()) == JFileChooser.APPROVE_OPTION) {
			caBundle.setText(chooser.getSelectedFile().getAbsolutePath());
		}
	}

	private void warnInsecure() {
		if (!verifyTls.isSelected()) {
			setStatusText("TLS verification is disabled. Your API key can be intercepted on the network.", MessageType.WARNING);
		}
		else {
			setStatusText("");
		}
	}

	private PluginSettings collect() {
		PluginSettings s = original.copy();
		s.setApiHost(host.getText().isBlank() ? PluginSettings.DEFAULT_HOST : host.getText());
		if (key.isEnabled()) {
			s.setApiKey(new String(key.getPassword()));
		}
		s.setVerifyTls(verifyTls.isSelected());
		s.setCaBundle(caBundle.getText());
		s.setDashboardUrl(dashboard.getText());
		s.setPollSeconds((Integer) poll.getValue());
		s.setAppearance(APPEARANCE_VALUES[Math.max(0, appearance.getSelectedIndex())]);
		return s;
	}

	private PluginSettings validate() {
		PluginSettings s = collect();
		Optional<String> err = PluginSettings.validateHost(s.getApiHost());
		if (err.isPresent()) {
			setStatusText(err.get(), MessageType.ERROR);
			return null;
		}
		if (s.getApiKey().isBlank()) {
			setStatusText("An API key is required.", MessageType.ERROR);
			return null;
		}
		if (!s.getCaBundle().isBlank() && !Files.isRegularFile(Path.of(s.getCaBundle()))) {
			setStatusText("The CA bundle path does not exist.", MessageType.ERROR);
			return null;
		}
		return s;
	}

	private void testConnection() {
		PluginSettings s = validate();
		if (s == null) {
			return;
		}
		test.setEnabled(false);
		setStatusText("Contacting the server…", MessageType.INFO);
		async.run(() -> {
			new MagicClient(s).ping();
			return s.getApiBaseUrl();
		}, url -> setStatusText("Connected to " + url + ".", MessageType.INFO),
			e -> setStatusText(e.getMessage(), MessageType.ERROR), () -> test.setEnabled(true));
	}

	@Override
	protected void okCallback() {
		PluginSettings s = validate();
		if (s == null) {
			return;
		}
		try {
			s.save();
		}
		catch (IOException e) {
			setStatusText("Could not save settings: " + e.getMessage(), MessageType.ERROR);
			return;
		}
		saved = s;
		close();
	}

	@Override
	protected void cancelCallback() {
		saved = null;
		close();
	}

	/** @return the saved settings, or null when cancelled. */
	public static PluginSettings edit(Component parent, PluginSettings current) {
		SettingsDialog dialog = new SettingsDialog(current);
		DockingWindowManager.showDialog(parent, dialog);
		return dialog.saved;
	}
}
