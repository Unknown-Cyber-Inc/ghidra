package com.unknowncyber.ghidra.tools;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import ghidra.GhidraApplicationLayout;
import ghidra.GhidraLaunchable;
import ghidra.framework.Application;
import ghidra.framework.HeadlessGhidraApplicationConfiguration;
import ghidra.framework.model.Project;
import ghidra.framework.model.ProjectLocator;
import ghidra.framework.project.DefaultProjectManager;

/**
 * Create an empty Ghidra project without a GUI (the headless analyzer insists on importing a file)
 * and mark the CodeBrowser as a running tool in it, so the first time the project is opened in
 * the Ghidra GUI the CodeBrowser comes up straight away instead of only the project window.
 *
 * <pre>
 * support/launch.sh fg jdk NewProject "" "" com.unknowncyber.ghidra.tools.NewProject /home/ghidra/projects UnknownCyber
 * </pre>
 *
 * Exits 0 when the project exists afterwards (already existing projects are left alone).
 */
public final class NewProject implements GhidraLaunchable {

	/** Name of the tool in the user's tool chest to start with the project. */
	private static final String TOOL_NAME = "CodeBrowser";

	/**
	 * Minimal {@code projectState} as DefaultProject.save() would write it: one workspace with the
	 * CodeBrowser running.  No ROOT_NODE/plugin data, so the tool opens with the layout from the
	 * tool chest (docker/make_tool_config.py puts the Unknown Cyber panel there).
	 */
	private static final String PROJECT_STATE = """
		<?xml version="1.0" encoding="UTF-8"?>
		<PROJECT>
		    <TOOL_MANAGER ACTIVE_WORKSPACE="Workspace">
		        <WORKSPACE NAME="Workspace" ACTIVE="true">
		            <RUNNING_TOOL TOOL_NAME="%s">
		                <DATA_STATE />
		            </RUNNING_TOOL>
		        </WORKSPACE>
		    </TOOL_MANAGER>
		</PROJECT>
		""".formatted(TOOL_NAME);

	private static final class Manager extends DefaultProjectManager {
		// DefaultProjectManager's constructor is protected
	}

	@Override
	public void launch(GhidraApplicationLayout layout, String[] args) throws Exception {
		if (args.length != 2) {
			System.err.println("usage: NewProject <directory> <project name>");
			System.exit(2);
		}
		File dir = new File(args[0]).getAbsoluteFile();
		Application.initializeApplication(layout, new HeadlessGhidraApplicationConfiguration()); // registers ghidra: URLs
		ProjectLocator locator = new ProjectLocator(dir.getPath(), args[1]);
		if (locator.getProjectDir().isDirectory() && locator.getMarkerFile().isFile()) {
			System.out.println("project already exists: " + locator.getMarkerFile());
			return;
		}
		dir.mkdirs();
		Manager manager = new Manager();
		Project project = manager.createProject(locator, null, false);
		project.close();
		File state = new File(locator.getProjectDir(), "projectState");
		Files.writeString(state.toPath(), PROJECT_STATE, StandardCharsets.UTF_8);
		System.out.println("created " + locator.getMarkerFile() + " (opens with " + TOOL_NAME + ")");
	}
}
