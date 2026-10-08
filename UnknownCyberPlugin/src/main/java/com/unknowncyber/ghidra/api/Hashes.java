package com.unknowncyber.ghidra.api;

import java.util.Locale;
import java.util.regex.Pattern;

/** Validation for identifiers that end up in request paths. */
public final class Hashes {

	private static final Pattern HEX_HASH = Pattern.compile("^(?:[0-9a-f]{32}|[0-9a-f]{40}|[0-9a-f]{64}|[0-9a-f]{128})$");
	private static final Pattern RVA = Pattern.compile("^0x[0-9a-f]{1,16}$");
	private static final Pattern ID = Pattern.compile("^[0-9a-zA-Z_\\-:.]{1,128}$");

	private Hashes() {
	}

	public static String requireHash(String value, String what) throws ApiError {
		String v = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
		if (!HEX_HASH.matcher(v).matches()) {
			throw new ApiError("Invalid " + what + ": '" + abbreviate(v) + "'");
		}
		return v;
	}

	public static String requireRva(String value) throws ApiError {
		String v = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
		if (!RVA.matcher(v).matches()) {
			throw new ApiError("Invalid procedure address: '" + abbreviate(v) + "'");
		}
		return v;
	}

	public static String requireId(String value, String what) throws ApiError {
		String v = value == null ? "" : value.trim();
		if (!ID.matcher(v).matches()) {
			throw new ApiError("Invalid " + what + ": '" + abbreviate(v) + "'");
		}
		return v;
	}

	public static String requireText(String text, int limit) throws ApiError {
		String t = text == null ? "" : text.strip();
		if (t.isEmpty()) {
			throw new ApiError("Text must not be empty.");
		}
		if (t.length() > limit) {
			throw new ApiError("Text is too long (limit " + limit + " characters).");
		}
		return t;
	}

	public static boolean isHash(String value) {
		return value != null && HEX_HASH.matcher(value.trim().toLowerCase(Locale.ROOT)).matches();
	}

	private static String abbreviate(String v) {
		return v.length() <= 16 ? v : v.substring(0, 16) + "…";
	}
}
