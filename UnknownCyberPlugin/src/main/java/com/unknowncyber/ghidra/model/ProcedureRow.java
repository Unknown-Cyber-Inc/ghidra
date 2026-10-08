package com.unknowncyber.ghidra.model;

import java.util.List;

/** A procedure as listed by the file genomics endpoint. */
public record ProcedureRow(String startEa, String name, String hardHash, String binaryId, int occurrenceCount,
		int blockCount, int codeCount, String status, int noteCount, int tagCount, List<String> strings,
		List<String> apiCalls) {

	public long rva() {
		try {
			String s = startEa.startsWith("0x") ? startEa.substring(2) : startEa;
			return Long.parseUnsignedLong(s, 16);
		}
		catch (NumberFormatException e) {
			return -1;
		}
	}

	public String displayName() {
		return name == null || name.isBlank() ? startEa : startEa + " - " + name;
	}

	public ProcedureRow withName(String newName) {
		return new ProcedureRow(startEa, newName, hardHash, binaryId, occurrenceCount, blockCount, codeCount, status,
			noteCount, tagCount, strings, apiCalls);
	}
}
