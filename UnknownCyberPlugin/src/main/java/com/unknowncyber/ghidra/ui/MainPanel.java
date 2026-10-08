package com.unknowncyber.ghidra.ui;

import java.awt.BorderLayout;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

import java.awt.CardLayout;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.SwingConstants;
import javax.swing.Timer;

import com.unknowncyber.ghidra.api.ApiError;
import com.unknowncyber.ghidra.api.MagicClient;
import com.unknowncyber.ghidra.config.PluginSettings;
import com.unknowncyber.ghidra.export.DisassemblyExporter;
import com.unknowncyber.ghidra.export.DisassemblyExporter.ExportException;
import com.unknowncyber.ghidra.export.DisassemblyExporter.ExportResult;
import com.unknowncyber.ghidra.model.AnalysisVersion;
import com.unknowncyber.ghidra.model.FileInfo;
import com.unknowncyber.ghidra.model.ProcedureCode;
import com.unknowncyber.ghidra.model.ProcedureRow;
import com.unknowncyber.ghidra.model.SimilarProcedure;
import com.unknowncyber.ghidra.model.UploadStatus;
import com.unknowncyber.ghidra.ui.InspectorPanel.Target;
import com.unknowncyber.ghidra.ui.Ui.Kind;

import ghidra.program.model.listing.Program;
import ghidra.program.util.GhidraProgramUtilities;
import ghidra.util.Msg;
import ghidra.util.exception.CancelledException;
import ghidra.util.task.TaskBuilder;

/** Everything inside the dock window; one instance per plugin, re-targeted when the program changes. */
public final class MainPanel extends JPanel {

	private static final long serialVersionUID = 1L;

	/** Upload the panel is tracking until the server finishes processing it. */
	private static final class PendingUpload {
		final String binaryId;
		final String kind; // original | container
		final String label;
		UploadStatus status;

		PendingUpload(String binaryId, String kind, String label) {
			this.binaryId = binaryId;
			this.kind = kind;
			this.label = label;
		}
	}

	private final Async async = new Async();
	private final Async uploads = new Async();
	private PluginSettings settings = PluginSettings.load();
	private PluginSettings clientSettings;
	private MagicClient client;
	private Program program;
	private String programMd5 = "";
	private long imageBase;
	private final List<AnalysisVersion> versions = new ArrayList<>();
	private AnalysisVersion version;
	private final List<PendingUpload> pending = new ArrayList<>();
	private final Timer pollTimer = new Timer(20_000, e -> pollPending());

	public final HeaderPanel header = new HeaderPanel();
	public final Banner banner = new Banner();
	public final ProceduresPanel procedures = new ProceduresPanel();
	public final InspectorPanel inspector = new InspectorPanel(() -> client);
	private final CardLayout stackLayout = new CardLayout();
	private final JPanel stack = new JPanel(stackLayout);
	private static final String CARD_CONTENT = "content";
	private static final String CARD_CONNECT = "connect";

	private Consumer<Long> goToHandler = addr -> {
	};

	public MainPanel() {
		super(new BorderLayout(0, 10));
		setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
		setOpaque(true);
		if (Brand.isActive()) {
			setBackground(Brand.INK);
		}
		JPanel north = new JPanel(new BorderLayout(0, 10));
		north.setOpaque(false);
		north.add(header, BorderLayout.NORTH);
		north.add(banner, BorderLayout.SOUTH);
		add(north, BorderLayout.NORTH);
		JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, procedures, inspector);
		split.setResizeWeight(0.42);
		split.setBorder(null);
		split.setOpaque(false);
		split.setDividerSize(10);
		if (Brand.isActive()) {
			split.putClientProperty("FlatLaf.style", "background: #150A24; gripColor: #150A24");
		}
		stack.setOpaque(false);
		stack.add(split, CARD_CONTENT);
		stack.add(buildConnectState(), CARD_CONNECT);
		add(stack, BorderLayout.CENTER);

		header.uploadButton().addActionListener(e -> upload());
		header.refreshButton().addActionListener(e -> refresh());
		header.settingsButton().addActionListener(e -> openSettings());
		header.dashboardButton().addActionListener(e -> openDashboard());
		header.onVersionChanged(this::onVersionChanged);
		procedures.onLoad(this::loadProcedures);
		procedures.onSelected(row -> inspector.showProcedure(row == null ? null : Target.of(row)));
		procedures.onJump(row -> goTo(row.startEa()));
		procedures.onRename(row -> rename(Target.of(row)));
		inspector.procedureTab.onGoTo(t -> goTo(t.rva()));
		inspector.procedureTab.onRename(this::rename);
		inspector.procedureTab.onCompare(this::compare);
		pollTimer.setRepeats(true);
		refresh();
	}

	/** Centred column: shield, title, copy, primary "Open settings" (design 1i). */
	private JPanel buildConnectState() {
		JPanel page = new JPanel();
		page.setLayout(new BoxLayout(page, BoxLayout.Y_AXIS));
		page.setOpaque(false);
		page.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
		page.add(Box.createVerticalGlue());
		javax.swing.Icon shield = Brand.shieldScaled(50);
		if (shield != null) {
			JLabel logo = new JLabel(shield);
			page.add(Brand.centred(logo));
			page.add(Box.createVerticalStrut(10));
		}
		page.add(Brand.centred(Brand.title("Connect to Unknown Cyber", 14f)));
		page.add(Box.createVerticalStrut(6));
		JLabel copy = Brand.muted("Enter your Unknown Cyber API host and key to get started.");
		copy.setHorizontalAlignment(SwingConstants.CENTER);
		page.add(Brand.centred(copy));
		page.add(Box.createVerticalStrut(12));
		JButton open = Brand.primary("Open settings");
		open.setAlignmentX(CENTER_ALIGNMENT);
		open.addActionListener(e -> openSettings());
		page.add(open);
		page.add(Box.createVerticalGlue());
		page.add(Box.createVerticalGlue());
		return page;
	}

	private void showContent(boolean configured) {
		stackLayout.show(stack, configured ? CARD_CONTENT : CARD_CONNECT);
	}

	// ---------------------------------------------------------------- lifecycle

	public void setGoToHandler(Consumer<Long> handler) {
		goToHandler = handler;
	}

	public void setProgram(Program p) {
		if (p == program) {
			return;
		}
		program = p;
		pending.clear();
		pollTimer.stop();
		header.strip().clear();
		version = null;
		if (p == null) {
			programMd5 = "";
			imageBase = 0;
		}
		else {
			programMd5 = p.getExecutableMD5() == null ? "" : p.getExecutableMD5().toLowerCase(Locale.ROOT);
			imageBase = p.getImageBase() == null ? 0 : p.getImageBase().getOffset();
		}
		procedures.setImageBase(imageBase);
		refresh();
	}

	public void onCursorFunction(Long functionEntry) {
		procedures.onCursorFunction(functionEntry);
	}

	public void dispose() {
		pollTimer.stop();
		async.invalidate();
		procedures.dispose();
	}

	// ---------------------------------------------------------------- settings / client

	private boolean buildClient() {
		if (client != null && settings.equals(clientSettings)) {
			return true;
		}
		try {
			client = new MagicClient(settings);
			clientSettings = settings.copy();
			return true;
		}
		catch (ApiError e) {
			client = null;
			clientSettings = null;
			if (settings.isConfigured()) {
				banner.error(e.getMessage());
			}
			return false;
		}
	}

	public void openSettings() {
		PluginSettings updated = SettingsDialog.edit(this, settings);
		if (updated == null) {
			return;
		}
		boolean appearanceChanged = !updated.getAppearance().equals(settings.getAppearance());
		settings = updated;
		Brand.refresh();
		banner.clear();
		refresh();
		if (appearanceChanged) {
			banner.info("Appearance changes apply the next time the panel is opened.");
		}
	}

	// ---------------------------------------------------------------- refresh

	public void refresh() {
		banner.clear();
		if (!buildClient()) {
			header.setStatus("Not configured", Kind.MUTED);
			header.setActionsEnabled(false, true, false);
			header.setVersions(List.of(), null);
			showContent(false);
			return;
		}
		showContent(true);
		if (program == null || programMd5.isEmpty()) {
			header.setFile(null, "");
			header.setStatus("No program", Kind.MUTED);
			header.setActionsEnabled(false, true, false);
			header.setVersions(List.of(), null);
			banner.warning("Open a program to use the Unknown Cyber panel.");
			procedures.clear();
			inspector.fileTab.showFile("", true, null);
			inspector.showProcedure(null);
			return;
		}
		header.setFile(program.getName(), programMd5, archBits(program), formatOf(program));
		header.setStatus("Checking…", Kind.INFO);
		header.setActionsEnabled(false, false, false);
		MagicClient c = client;
		String md5 = programMd5;
		async.invalidate();
		async.run(() -> c.getFile(md5, true), this::onRefreshed, this::onRefreshFailed);
	}

	private void onRefreshFailed(Exception e) {
		header.setStatus("Offline", Kind.ERROR);
		header.setActionsEnabled(false, true, false);
		String msg = e.getMessage();
		if (e instanceof ApiError ae && ae.isUnauthorized()) {
			banner.show(Kind.ERROR, msg, "Open settings", this::openSettings);
		}
		else {
			banner.show(Kind.ERROR, msg, "Retry", this::refresh);
		}
	}

	private void onRefreshed(Optional<FileInfo> result) {
		FileInfo info = result.orElse(null);
		versions.clear();
		if (info != null) {
			String originalId = info.sha1().isEmpty() ? programMd5 : info.sha1();
			versions.add(new AnalysisVersion("Original file", originalId, "original", info.createTime()));
			versions.addAll(info.children());
		}
		for (PendingUpload p : pending) {
			if (versions.stream().noneMatch(v -> v.binaryId().equals(p.binaryId))) {
				versions.add(new AnalysisVersion(p.label, p.binaryId, p.kind, ""));
			}
		}
		header.setActionsEnabled(true, true, info != null);
		if (versions.isEmpty()) {
			header.setStatus("Not uploaded", Kind.WARNING);
			header.setVersions(List.of(), null);
			banner.show(Kind.INFO,
				"This file has not been uploaded to Unknown Cyber yet. Upload the binary or a disassembly export to get started.",
				"Upload…", this::upload);
			procedures.clear();
			inspector.fileTab.showFile("", true, null);
			inspector.showProcedure(null);
			return;
		}
		String status = info == null ? "" : info.status().toLowerCase(Locale.ROOT);
		boolean anyPending = pending.stream().anyMatch(p -> p.status == null || !p.status.isFinished());
		if (status.equals("pending") || anyPending) {
			header.setStatus("Processing", Kind.INFO);
		}
		else if (status.equals("failure")) {
			header.setStatus("Processing failed", Kind.ERROR);
		}
		else {
			header.setStatus("Ready", Kind.SUCCESS);
		}
		String preferred = version != null ? version.binaryId()
				: versions.size() > 1 ? versions.get(versions.size() - 1).binaryId() : versions.get(0).binaryId();
		header.setVersions(versions, preferred);
		onVersionChanged(header.currentVersion());
		if (!pending.isEmpty()) {
			pollTimer.setDelay(Math.max(5, settings.getPollSeconds()) * 1000);
			pollTimer.setInitialDelay(0);
			pollTimer.restart();
		}
	}

	private static int archBits(Program p) {
		try {
			int pointer = p.getLanguage().getDefaultSpace().getPointerSize();
			return pointer == 4 ? 32 : pointer == 8 ? 64 : 0;
		}
		catch (RuntimeException e) {
			return 0;
		}
	}

	/** "Portable Executable (PE)" → "PE"; "Executable and Linking Format (ELF)" → "ELF". */
	private static String formatOf(Program p) {
		String f = p.getExecutableFormat();
		if (f == null || f.isBlank()) {
			return "";
		}
		int open = f.lastIndexOf('(');
		if (open >= 0 && f.endsWith(")")) {
			return f.substring(open + 1, f.length() - 1);
		}
		return f.split("\\s+")[0];
	}

	// ---------------------------------------------------------------- versions

	private void onVersionChanged(AnalysisVersion v) {
		AnalysisVersion previous = version;
		version = v;
		if (v == null) {
			procedures.clear();
			inspector.fileTab.showFile("", true, null);
			inspector.showProcedure(null);
			return;
		}
		if (previous == null || !previous.binaryId().equals(v.binaryId())) {
			procedures.clear();
			inspector.showProcedure(null);
			inspector.fileTab.showFile(v.binaryId(), true, HeaderPanel.label(v) + " · " + Ui.shortHash(v.binaryId(), 20));
			inspector.setSelectedComponent(inspector.fileTab);
		}
		if (v.isContainer()) {
			header.setVersionHint("Still processing on the server; procedures appear when it finishes.");
		}
		else if (v.isOriginal()) {
			header.setVersionHint("Server-side analysis of the original binary.");
		}
		else {
			header.setVersionHint("Disassembly uploaded from a disassembler; addresses may not line up with this program.");
		}
	}

	// ---------------------------------------------------------------- procedures

	private void loadProcedures() {
		MagicClient c = client;
		AnalysisVersion v = version;
		if (c == null || v == null) {
			procedures.banner().warning("Select an analysis version first.");
			return;
		}
		if (v.isContainer()) {
			procedures.banner().info("This upload is still being processed. Try again in a moment.");
			return;
		}
		procedures.banner().clear();
		procedures.setLoading(true);
		String id = v.binaryId();
		async.run(() -> c.listProcedures(id), rows -> {
			if (version == null || !version.binaryId().equals(id)) {
				return;
			}
			procedures.setProcedures(rows);
			if (rows.isEmpty()) {
				procedures.banner().info("The server has no procedures for this version yet.");
			}
		}, e -> procedures.banner().error(e.getMessage()), () -> procedures.setLoading(false));
	}

	private void goTo(String rvaText) {
		long rva;
		try {
			String s = rvaText.startsWith("0x") ? rvaText.substring(2) : rvaText;
			rva = Long.parseUnsignedLong(s, 16);
		}
		catch (NumberFormatException e) {
			return;
		}
		goToHandler.accept(rva + imageBase);
	}

	private void rename(Target target) {
		MagicClient c = client;
		if (c == null) {
			return;
		}
		String name = TextEditorDialog.ask(this, "Rename procedure on server", target.name(), false, "New procedure name");
		if (name == null || name.isBlank() || name.equals(target.name())) {
			return;
		}
		async.run(() -> {
			c.renameProcedure(target.binaryId(), target.rva(), name);
			return null;
		}, ignored -> {
			inspector.procedureTab.updateName(name);
			if (target.row() != null) {
				procedures.update(target.row().withName(name));
			}
			banner.success("Renamed " + target.rva() + " to '" + name + "' on the server.");
		}, e -> banner.error(e.getMessage()));
	}

	private void compare(Target target, SimilarProcedure other) {
		MagicClient c = client;
		if (c == null) {
			return;
		}
		banner.info("Fetching procedure code…");
		async.run(() -> {
			ProcedureCode a = c.getProcedureCode(target.binaryId(), target.rva());
			ProcedureCode b = c.getProcedureCode(other.binaryId(), other.startEa());
			return new ProcedureCode[] { a, b };
		}, codes -> {
			banner.clear();
			CompareDialog.show(this, codes[0], codes[1]);
		}, e -> banner.error(e.getMessage()));
	}

	// ---------------------------------------------------------------- uploads

	public void upload() {
		MagicClient c = client;
		Program p = program;
		if (c == null || p == null) {
			return;
		}
		Path binary = originalBinaryPath(p);
		boolean binaryAvailable = binary != null && binary.toFile().isFile();
		boolean analyzed = !GhidraProgramUtilities.shouldAskToAnalyze(p);
		UploadDialog.Selection sel = UploadDialog.ask(this, binaryAvailable, analyzed);
		if (sel == null || sel.choice() == null) {
			return;
		}
		if (sel.choice() == UploadDialog.Choice.BINARY) {
			uploadBinary(binary.toFile(), sel.skipUnpack());
		}
		else {
			uploadDisassembly(binary);
		}
	}

	private static Path originalBinaryPath(Program p) {
		String path = p.getExecutablePath();
		if (path == null || path.isBlank()) {
			return null;
		}
		try {
			return Path.of(path);
		}
		catch (RuntimeException e) {
			return null;
		}
	}

	private void startUpload(String label) {
		banner.info(label + "… this can take a while for large files.");
		header.setActionsEnabled(false, false, true);
	}

	private void finishUpload() {
		header.setActionsEnabled(true, true, true);
	}

	private void registerPending(String binaryId, String kind, String label) {
		if (pending.stream().noneMatch(p -> p.binaryId.equals(binaryId))) {
			pending.add(new PendingUpload(binaryId, kind, label));
		}
	}

	private void uploadBinary(File file, boolean skipUnpack) {
		MagicClient c = client;
		int bits = program == null ? -1 : DisassemblyExporter.architectureBits(program);
		startUpload("Uploading the original binary");
		uploads.run(() -> c.uploadBinary(file, skipUnpack, bits), sha1 -> {
			registerPending(sha1, "original", "Original file");
			banner.success("Binary uploaded. Processing status is shown above.");
			version = null;
			refresh();
		}, e -> banner.error("Upload failed: " + e.getMessage()), this::finishUpload);
	}

	private void uploadDisassembly(Path binary) {
		MagicClient c = client;
		Program p = program;
		if (c == null || p == null) {
			return;
		}
		ExportResult[] holder = new ExportResult[1];
		Exception[] failure = new Exception[1];
		TaskBuilder.withRunnable(monitor -> {
			try {
				holder[0] = DisassemblyExporter.export(p, binary, monitor);
			}
			catch (ExportException | CancelledException e) {
				failure[0] = e;
			}
		}).setTitle("Exporting disassembly for Unknown Cyber").setCanCancel(true).setHasProgress(true).launchModal();

		if (failure[0] instanceof CancelledException) {
			banner.info("Export cancelled.");
			return;
		}
		if (failure[0] != null || holder[0] == null) {
			String msg = failure[0] == null ? "Export failed." : failure[0].getMessage();
			Msg.showError(this, this, "Disassembly export", msg);
			return;
		}
		ExportResult result = holder[0];
		startUpload("Uploading " + result.procedureCount() + " procedures");
		uploads.run(() -> {
			try {
				return c.uploadDisassembly(result.zipFile().toFile());
			}
			finally {
				result.cleanup();
			}
		}, sha1 -> {
			registerPending(sha1, "container", "Disassembly upload (this session)");
			banner.success("Disassembly uploaded. The processed version appears in the version list when the server finishes.");
			refresh();
		}, e -> banner.error("Upload failed: " + e.getMessage()), this::finishUpload);
	}

	// ---------------------------------------------------------------- status polling

	private void pollPending() {
		MagicClient c = client;
		if (c == null || pending.isEmpty()) {
			pollTimer.stop();
			header.strip().clear();
			return;
		}
		List<PendingUpload> snapshot = new ArrayList<>(pending);
		async.run(() -> {
			List<Object[]> results = new ArrayList<>();
			for (PendingUpload pu : snapshot) {
				UploadStatus status = c.uploadStatus(pu.binaryId);
				FileInfo info = pu.kind.equals("container") ? c.getFile(pu.binaryId, true).orElse(null) : null;
				results.add(new Object[] { pu, status, info });
			}
			return results;
		}, this::onPolled, e -> Msg.info(this, "Upload status poll failed: " + e.getMessage()));
	}

	private void onPolled(List<Object[]> results) {
		boolean changed = false;
		UploadStatus latest = null;
		for (Object[] r : results) {
			PendingUpload pu = (PendingUpload) r[0];
			UploadStatus status = (UploadStatus) r[1];
			FileInfo info = (FileInfo) r[2];
			pu.status = status;
			latest = status;
			if (info != null && !info.children().isEmpty()) {
				AnalysisVersion child = info.children().get(info.children().size() - 1);
				pending.remove(pu);
				if (version == null || version.binaryId().equals(pu.binaryId)) {
					version = child;
				}
				changed = true;
			}
			else if (status.isFinished()) {
				pending.remove(pu);
				changed = true;
			}
		}
		if (latest != null) {
			header.strip().show(latest);
		}
		if (changed) {
			refresh();
		}
		if (pending.isEmpty()) {
			pollTimer.stop();
		}
	}

	// ---------------------------------------------------------------- misc

	private void openDashboard() {
		MagicClient c = client;
		AnalysisVersion v = version != null ? version : versions.isEmpty() ? null : versions.get(0);
		if (c == null || v == null) {
			return;
		}
		try {
			Ui.openUrl(this, c.dashboardUrl(v.binaryId()));
		}
		catch (ApiError e) {
			banner.error(e.getMessage());
		}
	}
}
