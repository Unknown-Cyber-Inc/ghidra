package com.unknowncyber.ghidra.export;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Converts a mnemonic and its operands into the Prolog term format the Unknown Cyber genomics
 * pipeline consumes.
 *
 * <p>The transformation rules are the ones the backend was built against; the port fixes the
 * reference-equality loop termination of the original and makes every step explicit.
 */
public final class Prolog {

	/**
	 * Pointer size keywords, longest first. Order matters: "dword ptr" and "qword ptr" both contain
	 * "word ptr", so a shorter key must never be tested before a longer one that contains it. (The
	 * previous implementation iterated a HashMap and could emit {@code wptr} for a dword access.)
	 */
	private static final List<Map.Entry<String, String>> POINTER_TYPES = List.of(
		Map.entry("xmmword ptr", "b16ptr"), Map.entry("ymmword ptr", "b32ptr"), Map.entry("16-byte ptr", "b16ptr"),
		Map.entry("64-byte ptr", "b64ptr"), Map.entry("dword ptr", "dptr"), Map.entry("qword ptr", "qptr"),
		Map.entry("tword ptr", "tbptr"), Map.entry("word ptr", "wptr"), Map.entry("byte ptr", "bptr"));

	private Prolog() {
	}

	/** {@code dword ptr [ESP + 0x8]} → {@code dptr(esp + 0x8)}; other operands are lower-cased only. */
	public static String pointerOperand(String input) {
		String operand = input.toLowerCase(Locale.ROOT);
		for (Map.Entry<String, String> entry : POINTER_TYPES) {
			if (operand.contains(entry.getKey())) {
				int open = operand.indexOf('[');
				int close = operand.indexOf(']');
				if (open < 0 || close < open) {
					return entry.getValue() + "(" + operand.replace(entry.getKey(), "").trim() + ")";
				}
				return entry.getValue() + "(" + operand.substring(open + 1, close) + ")";
			}
		}
		return operand;
	}

	/** Strip leading underscores, which Prolog cannot parse as an atom prefix. */
	public static String cleanMnemonic(String mnemonic) {
		return mnemonic.replaceAll("^_+", "").trim().toLowerCase(Locale.ROOT);
	}

	/** Normalise operand text into something the backend's Prolog parser accepts. */
	public static String cleanOperand(String input, String mnemonic) {
		String previous = null;
		String current = input;
		int guard = 0;
		while (!current.equals(previous) && guard++ < 16) {
			previous = current;
			current = cleanOnce(current, mnemonic);
		}
		return current;
	}

	private static String cleanOnce(String input, String mnemonic) {
		String op = input;
		op = op.replaceAll("#+", "").trim(); // immediates marked with '#'
		op = op.replaceAll("--+", "-").trim(); // collapse multiple negatives
		op = op.replaceAll("^:+", "").trim(); // stray leading/trailing colons
		op = op.replaceAll(":+$", "").trim();
		op = op.replaceAll("^_+", "").trim(); // leading underscores
		op = op.replaceAll("!+$", "").trim(); // write-back markers
		op = op.replaceAll("!+,", ",").trim();
		op = op.replaceAll("[+]+$", "").trim(); // trailing plus signs
		op = op.replaceAll("^,+", "").trim(); // leading commas
		op = op.replaceAll("([a-z]) +([0-9])", "$1$2").trim(); // "lbl 8" -> "lbl8"
		op = op.replaceAll("([)])[.][lw](,|$)", "$1$2").trim(); // trailing .l / .w size suffixes
		// Architectures where Ghidra prints "20(r1)" instead of a sized pointer: infer the width.
		if (op.matches("^-?[0-9]+[(]-?[a-z0-9]+[)]$")) {
			String[] parts = op.split("[(]");
			String rebuilt = "(" + parts[0] + " + " + parts[1];
			String m = mnemonic.toLowerCase(Locale.ROOT);
			op = (m.contains("b") ? "bptr" : "dptr") + rebuilt;
		}
		return op;
	}

	/**
	 * Build the Prolog term for an instruction.
	 *
	 * <p>{@code ret} → {@code ret}; {@code mov eax, dword ptr [ebx+4]} → {@code mov(eax,dptr(ebx+4))}.
	 */
	public static String formatInstruction(String mnemonic, List<String> operands) {
		String mnem = mnemonic.toLowerCase(Locale.ROOT);
		if (operands.isEmpty()) {
			return mnem;
		}
		List<String> cleaned = new ArrayList<>(operands.size());
		for (String op : operands) {
			String converted = AddressText.hexToDecimal(pointerOperand(op), true);
			cleaned.add(cleanOperand(converted, mnem));
		}
		String joined = "(" + String.join(",", cleaned) + ")";
		return mnem + joined.replaceAll("--+", "-");
	}
}
