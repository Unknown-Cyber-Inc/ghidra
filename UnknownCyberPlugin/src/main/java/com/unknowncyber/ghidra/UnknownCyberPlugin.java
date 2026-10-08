package com.unknowncyber.ghidra;

import ghidra.app.plugin.PluginCategoryNames;
import ghidra.app.plugin.ProgramPlugin;
import ghidra.app.services.GoToService;
import ghidra.framework.plugintool.PluginInfo;
import ghidra.framework.plugintool.PluginTool;
import ghidra.framework.plugintool.util.PluginStatus;
import ghidra.program.model.listing.Program;
import ghidra.program.util.ProgramLocation;

//@formatter:off
@PluginInfo(
	status = PluginStatus.RELEASED,
	packageName = UnknownCyberPlugin.PACKAGE,
	category = PluginCategoryNames.ANALYSIS,
	shortDescription = "Unknown Cyber MAGIC integration",
	description = "Upload programs to Unknown Cyber MAGIC, browse procedure genomics, annotate files and "
		+ "procedures with notes and tags, and compare similar procedures across your corpus.",
	servicesRequired = { GoToService.class }
)
//@formatter:on
public final class UnknownCyberPlugin extends ProgramPlugin {

	public static final String PACKAGE = "Unknown Cyber";

	private final UnknownCyberProvider provider;
	private boolean shownOnce;

	public UnknownCyberPlugin(PluginTool tool) {
		super(tool);
		provider = new UnknownCyberProvider(tool, getName());
	}

	@Override
	protected void programActivated(Program program) {
		provider.setProgram(program);
		if (!shownOnce) {
			// Surface the panel the first time a program is opened; afterwards the user's layout wins.
			shownOnce = true;
			tool.showComponentProvider(provider, true);
		}
	}

	@Override
	protected void programDeactivated(Program program) {
		if (provider.getProgram() == program) {
			provider.setProgram(null);
		}
	}

	@Override
	protected void locationChanged(ProgramLocation loc) {
		provider.locationChanged(loc);
	}

	@Override
	protected void dispose() {
		provider.dispose();
		super.dispose();
	}
}
