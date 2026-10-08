package com.unknowncyber.ghidra;

import ghidra.framework.plugintool.util.PluginPackage;
import resources.Icons;

/** Groups the plugin under its own heading in Ghidra's plugin configuration dialog. */
public final class UnknownCyberPluginPackage extends PluginPackage {

	public UnknownCyberPluginPackage() {
		super(UnknownCyberPlugin.PACKAGE, Icons.INFO_ICON, "Integration with the Unknown Cyber MAGIC platform",
			FEATURE_PRIORITY);
	}
}
