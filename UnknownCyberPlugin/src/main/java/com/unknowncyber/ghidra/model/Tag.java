package com.unknowncyber.ghidra.model;

/** A tag attached to a file, procedure or procedure group. */
public record Tag(String id, String name, String username, String createTime, String color) {

	@Override
	public String toString() {
		return name == null ? "" : name;
	}
}
