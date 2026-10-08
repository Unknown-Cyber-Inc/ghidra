package com.unknowncyber.ghidra.model;

/** A note attached to a file, procedure or procedure group. */
public record Note(String id, String text, String username, String createTime) {

	public Note withText(String newText) {
		return new Note(id, newText, username, createTime);
	}

	@Override
	public String toString() {
		return text == null ? "" : text;
	}
}
