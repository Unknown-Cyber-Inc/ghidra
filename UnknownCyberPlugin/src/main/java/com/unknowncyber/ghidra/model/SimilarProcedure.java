package com.unknowncyber.ghidra.model;

/** A procedure similar to the one being inspected. */
public record SimilarProcedure(String binaryId, String startEa, int blockCount, int codeCount) {
}
