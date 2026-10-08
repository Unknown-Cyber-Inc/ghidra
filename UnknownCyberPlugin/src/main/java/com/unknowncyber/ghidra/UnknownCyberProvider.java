package com.unknowncyber.ghidra;

import javax.swing.JComponent;

import com.unknowncyber.ghidra.ui.MainPanel;

import docking.ActionContext;
import docking.WindowPosition;
import docking.action.DockingAction;
import docking.action.ToolBarData;
import ghidra.app.services.GoToService;
import ghidra.framework.plugintool.ComponentProviderAdapter;
import ghidra.framework.plugintool.PluginTool;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.Program;
import ghidra.program.util.ProgramLocation;
import ghidra.util.Msg;
import resources.Icons;

/** The dockable "Unknown Cyber" window. */
public final class UnknownCyberProvider extends ComponentProviderAdapter {

	private final MainPanel panel = new MainPanel();
	private Program program;

	public UnknownCyberProvider(PluginTool tool, String owner) {
		super(tool, "Unknown Cyber", owner);
		setTitle("Unknown Cyber");
		setDefaultWindowPosition(WindowPosition.RIGHT);
		javax.swing.Icon shield = com.unknowncyber.ghidra.ui.Brand.shieldIcon(16);
		if (shield != null) {
			setIcon(shield);
		}
		panel.setGoToHandler(this::goTo);
		createActions(owner);
		addToTool();
	}

	private void createActions(String owner) {
		DockingAction refresh = new DockingAction("Refresh from Unknown Cyber", owner) {
			@Override
			public void actionPerformed(ActionContext context) {
				panel.refresh();
			}
		};
		refresh.setToolBarData(new ToolBarData(Icons.REFRESH_ICON, "1"));
		refresh.setDescription("Re-read what the server knows about this program");
		addLocalAction(refresh);

		DockingAction settings = new DockingAction("Unknown Cyber Settings", owner) {
			@Override
			public void actionPerformed(ActionContext context) {
				panel.openSettings();
			}
		};
		settings.setToolBarData(new ToolBarData(Icons.CONFIGURE_FILTER_ICON, "2"));
		settings.setDescription("API host, key and TLS settings");
		addLocalAction(settings);
	}

	@Override
	public JComponent getComponent() {
		return panel;
	}

	public void setProgram(Program p) {
		program = p;
		panel.setProgram(p);
	}

	public Program getProgram() {
		return program;
	}

	/** Called by the plugin on every listing location change; cheap, so always safe. */
	public void locationChanged(ProgramLocation loc) {
		if (program == null || loc == null || loc.getAddress() == null || !isVisible()) {
			return;
		}
		Function f = program.getFunctionManager().getFunctionContaining(loc.getAddress());
		panel.onCursorFunction(f == null ? null : f.getEntryPoint().getOffset());
	}

	private void goTo(long offset) {
		if (program == null) {
			return;
		}
		GoToService goToService = tool.getService(GoToService.class);
		if (goToService == null) {
			Msg.showWarn(this, panel, "Go to", "The GoTo service is not available in this tool.");
			return;
		}
		try {
			Address addr = program.getAddressFactory().getDefaultAddressSpace().getAddress(offset);
			if (!goToService.goTo(addr)) {
				Msg.showInfo(this, panel, "Go to", "Address " + addr + " is not in this program.");
			}
		}
		catch (RuntimeException e) {
			Msg.showWarn(this, panel, "Go to", "Could not navigate to 0x" + Long.toHexString(offset) + ": " + e.getMessage());
		}
	}

	public void dispose() {
		panel.dispose();
		removeFromTool();
	}
}
