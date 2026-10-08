package com.unknowncyber.ghidra.api;

import java.io.IOException;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.SSLException;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import ghidra.util.Msg;
import io.swagger.client.ApiException;

/**
 * A request failed. {@link #getMessage()} is safe and useful to show to a user; response bodies
 * only go to the debug log.
 */
public class ApiError extends Exception {

	private static final long serialVersionUID = 1L;

	private final int status;
	private final boolean retryable;

	public ApiError(String message) {
		this(message, -1, false, null);
	}

	public ApiError(String message, int status, boolean retryable, Throwable cause) {
		super(message, cause);
		this.status = status;
		this.retryable = retryable;
	}

	public int getStatus() {
		return status;
	}

	public boolean isNotFound() {
		return status == 404;
	}

	public boolean isUnauthorized() {
		return status == 401 || status == 403;
	}

	public boolean isRetryable() {
		return retryable;
	}

	/** Translate any exception thrown by the SDK or the JDK HTTP client. */
	public static ApiError from(Throwable t, String baseUrl) {
		if (t instanceof ApiError e) {
			return e;
		}
		if (t instanceof ApiException e) {
			return fromStatus(e.getCode(), e.getResponseBody(), e);
		}
		Throwable root = t;
		while (root.getCause() != null && root.getCause() != root) {
			root = root.getCause();
		}
		if (root instanceof SSLException) {
			return new ApiError("TLS certificate verification failed. If this is a self-hosted system, set a CA bundle in Settings.",
				-1, false, t);
		}
		if (root instanceof UnknownHostException || root instanceof ConnectException) {
			return new ApiError("Cannot reach " + baseUrl + " (" + root.getClass().getSimpleName() + ").", -1, true, t);
		}
		if (root instanceof HttpTimeoutException || root instanceof java.net.SocketTimeoutException) {
			return new ApiError("The request timed out.", -1, true, t);
		}
		if (root instanceof javax.ws.rs.ProcessingException || root instanceof IOException) {
			return new ApiError("Network error: " + shorten(root.getMessage()), -1, true, t);
		}
		return new ApiError("Request failed: " + shorten(root.toString()), -1, false, t);
	}

	public static ApiError fromStatus(int status, String body, Throwable cause) {
		String detail = extractDetail(body);
		String msg;
		if (status == 401 || status == 403) {
			msg = "The API key was rejected. Check it in Settings.";
		}
		else if (status == 404) {
			msg = "Not found on the Unknown Cyber server.";
		}
		else if (status == 429) {
			msg = "Rate limited by the server; try again shortly.";
		}
		else if (status >= 500) {
			msg = "The server returned an error (" + status + ").";
		}
		else {
			msg = "Request failed (" + status + ").";
		}
		if (!detail.isEmpty()) {
			msg = msg + " " + detail;
		}
		boolean retryable = status == 429 || status == 502 || status == 503 || status == 504;
		return new ApiError(msg, status, retryable, cause);
	}

	private static String extractDetail(String body) {
		if (body == null || body.isBlank()) {
			return "";
		}
		Msg.debug(ApiError.class, "API error body: " + shorten(body));
		try {
			JsonElement parsed = JsonParser.parseString(body);
			if (!parsed.isJsonObject()) {
				return "";
			}
			JsonObject obj = parsed.getAsJsonObject();
			List<String> parts = new ArrayList<>();
			if (obj.has("errors") && obj.get("errors").isJsonArray()) {
				JsonArray errors = obj.getAsJsonArray("errors");
				for (JsonElement el : errors) {
					if (!el.isJsonObject()) {
						continue;
					}
					JsonObject err = el.getAsJsonObject();
					String m = err.has("message") ? err.get("message").getAsString()
							: err.has("reason") ? err.get("reason").getAsString() : "";
					if (err.has("parameter") && !err.get("parameter").isJsonNull()) {
						m = m + " (" + err.get("parameter").getAsString() + ")";
					}
					if (!m.isBlank()) {
						parts.add(m);
					}
				}
			}
			if (parts.isEmpty() && obj.has("message") && !obj.get("message").isJsonNull()) {
				parts.add(obj.get("message").getAsString());
			}
			return shorten(String.join("; ", parts));
		}
		catch (RuntimeException e) {
			return "";
		}
	}

	private static String shorten(String s) {
		if (s == null) {
			return "";
		}
		return s.length() <= 200 ? s : s.substring(0, 199) + "…";
	}
}
