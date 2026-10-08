package com.unknowncyber.ghidra.model;

import java.util.List;

/** Disassembly text of one procedure, one list of lines per basic block. */
public record ProcedureCode(String binaryId, String startEa, String name, List<List<String>> blocks) {

	public String text() {
		StringBuilder sb = new StringBuilder();
		for (List<String> block : blocks) {
			if (sb.length() > 0) {
				sb.append("\n\n");
			}
			sb.append(String.join("\n", block));
		}
		return sb.toString();
	}
}
