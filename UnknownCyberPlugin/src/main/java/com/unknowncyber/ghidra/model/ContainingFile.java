package com.unknowncyber.ghidra.model;

/** A file that contains the inspected procedure group. */
public record ContainingFile(String sha1, String filename) {

	public String label() {
		return filename == null || filename.isEmpty() ? sha1 : filename;
	}
}
