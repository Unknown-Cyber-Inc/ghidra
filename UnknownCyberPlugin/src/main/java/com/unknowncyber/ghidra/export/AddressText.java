package com.unknowncyber.ghidra.export;

import java.math.BigInteger;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ghidra.program.model.address.Address;

/**
 * Hex/decimal text helpers used while building the disassembly export.
 *
 * <p>These reproduce the number formatting the Unknown Cyber backend has always received from the
 * Ghidra plugin (decimal immediates, two's-complement interpretation of hex literals), so the
 * behaviour is intentionally unchanged; only the implementation was cleaned up.
 */
public final class AddressText {

	private static final Pattern PURE_HEX = Pattern.compile("^[0-9a-f]+$");
	private static final Pattern PREFIXED_HEX = Pattern.compile("0x[0-9a-fA-F]+");
	private static final Pattern SUFFIXED_HEX = Pattern.compile("\\b[0-9a-fA-F]+h\\b");
	private static final Pattern WHOLE_HEX = Pattern.compile("^[0-9a-fA-F]+$");
	private static final java.util.Set<String> X86_H_REGISTERS = java.util.Set.of("ah", "bh", "ch", "dh");

	private AddressText() {
	}

	/** Address as a lower-case hex string without a space prefix ({@code ram:00401000} → {@code 00401000}). */
	public static String cleanAddress(String address) {
		String a = address == null ? "" : address.toLowerCase(Locale.ROOT);
		if (PURE_HEX.matcher(a).matches()) {
			return a;
		}
		int i = a.length() - 1;
		while (i >= 0 && isHex(a.charAt(i))) {
			i--;
		}
		return i < 0 ? a : a.substring(i + 1);
	}

	public static String cleanAddress(Address address) {
		return cleanAddress(address.toString());
	}

	/** Decimal (unsigned) value of an address, as the backend expects for {@code startEA}/{@code endEA}. */
	public static long toDecimal(Address address) {
		String hex = cleanAddress(address);
		try {
			return hex.isEmpty() ? address.getOffset() : Long.parseUnsignedLong(hex, 16);
		}
		catch (NumberFormatException e) {
			return address.getOffset();
		}
	}

	private static boolean isHex(char c) {
		return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
	}

	/** Two's-complement interpretation of a hex literal, sized by its digit count. */
	public static String twosComplement(String hex) {
		int len = hex.length();
		try {
			if (len < 4) {
				return Byte.toString((byte) Short.parseShort(hex, 16));
			}
			if (len < 8) {
				return Short.toString((short) Integer.parseInt(hex, 16));
			}
			if (len < 16) {
				return Integer.toString((int) Long.parseLong(hex, 16));
			}
			if (len < 32) {
				return Long.toString(new BigInteger(hex, 16).longValue());
			}
		}
		catch (NumberFormatException e) {
			// fall through: leave the literal untouched
		}
		return hex;
	}

	public static String toDecimalLiteral(String hex) {
		try {
			return new BigInteger(hex, 16).toString();
		}
		catch (NumberFormatException e) {
			return hex;
		}
	}

	/** Replace every {@code 0x…} and {@code …h} hex literal in {@code input} with its decimal value. */
	public static String hexToDecimal(String input, boolean useTwos) {
		if (input == null || input.isEmpty()) {
			return input;
		}
		String result = replaceAll(PREFIXED_HEX, input, 2, 0, useTwos);
		result = replaceAll(SUFFIXED_HEX, result, 0, 1, useTwos);
		if (result.equals(input) && WHOLE_HEX.matcher(input).matches()) {
			// A bare hex literal without prefix/suffix (e.g. "1a"); only when nothing else matched.
			return useTwos ? twosComplement(input) : toDecimalLiteral(input);
		}
		return result;
	}

	private static String replaceAll(Pattern pattern, String input, int prefixLen, int suffixLen, boolean useTwos) {
		Matcher m = pattern.matcher(input);
		StringBuilder sb = new StringBuilder();
		while (m.find()) {
			String match = m.group();
			if (suffixLen > 0 && X86_H_REGISTERS.contains(match.toLowerCase(Locale.ROOT))) {
				// "ah"/"bh"/"ch"/"dh" are registers, not Intel-style hex literals.
				m.appendReplacement(sb, Matcher.quoteReplacement(match));
				continue;
			}
			String hex = match.substring(prefixLen, match.length() - suffixLen);
			String replacement = useTwos ? twosComplement(hex) : toDecimalLiteral(hex);
			m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
		}
		m.appendTail(sb);
		return sb.toString();
	}
}
