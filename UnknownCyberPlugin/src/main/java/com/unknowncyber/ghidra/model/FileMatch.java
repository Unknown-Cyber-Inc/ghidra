package com.unknowncyber.ghidra.model;

/** A file similar to the one being inspected. */
public record FileMatch(String sha1, double maxSimilarity, String filename) {

	public String label() {
		return filename == null || filename.isEmpty() ? sha1 : filename;
	}
}
