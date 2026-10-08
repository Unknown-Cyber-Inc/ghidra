package com.unknowncyber.ghidra.model;

/**
 * One selectable server-side version of the loaded program.
 *
 * @param label human readable label
 * @param binaryId hash used for genomics queries
 * @param kind {@code original}, {@code content} (processed disassembly child) or {@code container}
 *            (an upload whose processed child is not available yet)
 * @param timestamp creation time when known
 */
public record AnalysisVersion(String label, String binaryId, String kind, String timestamp) {

	public boolean isOriginal() {
		return "original".equals(kind);
	}

	public boolean isContainer() {
		return "container".equals(kind);
	}
}
