package com.unknowncyber.ghidra.config;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import ghidra.framework.Application;
import ghidra.util.Msg;

/**
 * Persistent plugin configuration.
 *
 * <p>Resolution order (first wins):
 * <ol>
 * <li>Environment variables {@code UNKNOWNCYBER_API_HOST}, {@code UNKNOWNCYBER_API_KEY},
 * {@code UNKNOWNCYBER_CA_BUNDLE}, {@code UNKNOWNCYBER_INSECURE_TLS}.</li>
 * <li>{@code <ghidra user settings>/unknowncyber/settings.json} for non-secret values.</li>
 * <li>{@code <ghidra user settings>/unknowncyber/api.key} for the API key, written with owner-only
 * permissions on POSIX systems.</li>
 * </ol>
 *
 * <p>The previous implementation read {@code ~/.env} through dotenv and named the variable
 * {@code ADMIN_API_KEY}. Neither is supported any more.
 */
public final class PluginSettings {

	public static final String DEFAULT_HOST = "https://api.magic.unknowncyber.com";
	public static final String ENV_HOST = "UNKNOWNCYBER_API_HOST";
	public static final String ENV_KEY = "UNKNOWNCYBER_API_KEY";
	public static final String ENV_CA = "UNKNOWNCYBER_CA_BUNDLE";
	public static final String ENV_INSECURE = "UNKNOWNCYBER_INSECURE_TLS";

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private String apiHost = DEFAULT_HOST;
	private String apiKey = "";
	private boolean verifyTls = true;
	private String caBundle = "";
	private String dashboardUrl = "";
	private int pollSeconds = 20;
	/** brand (always the ink/cards look, default) | auto (dark themes only) | plain. */
	private String appearance = "brand";
	private boolean apiKeyFromEnvironment;

	public PluginSettings() {
	}

	public PluginSettings copy() {
		PluginSettings s = new PluginSettings();
		s.apiHost = apiHost;
		s.apiKey = apiKey;
		s.verifyTls = verifyTls;
		s.caBundle = caBundle;
		s.dashboardUrl = dashboardUrl;
		s.pollSeconds = pollSeconds;
		s.appearance = appearance;
		s.apiKeyFromEnvironment = apiKeyFromEnvironment;
		return s;
	}

	// ---------------------------------------------------------------- accessors

	public String getApiHost() {
		return apiHost;
	}

	public void setApiHost(String apiHost) {
		this.apiHost = apiHost == null ? "" : apiHost.trim();
	}

	/** Host with exactly one {@code /v2} suffix, as the generated client expects. */
	public String getApiBaseUrl() {
		return normalizeHost(apiHost);
	}

	public String getApiKey() {
		return apiKey;
	}

	public void setApiKey(String apiKey) {
		this.apiKey = apiKey == null ? "" : apiKey.trim();
	}

	public boolean isApiKeyFromEnvironment() {
		return apiKeyFromEnvironment;
	}

	public boolean isVerifyTls() {
		return verifyTls;
	}

	public void setVerifyTls(boolean verifyTls) {
		this.verifyTls = verifyTls;
	}

	public String getCaBundle() {
		return caBundle;
	}

	public void setCaBundle(String caBundle) {
		this.caBundle = caBundle == null ? "" : caBundle.trim();
	}

	public String getDashboardUrl() {
		return dashboardUrl;
	}

	public void setDashboardUrl(String dashboardUrl) {
		this.dashboardUrl = dashboardUrl == null ? "" : dashboardUrl.trim();
	}

	public int getPollSeconds() {
		return pollSeconds;
	}

	public void setPollSeconds(int pollSeconds) {
		this.pollSeconds = Math.max(5, Math.min(600, pollSeconds));
	}

	public String getAppearance() {
		return appearance;
	}

	public void setAppearance(String value) {
		String v = value == null ? "" : value.trim().toLowerCase();
		this.appearance = v.equals("auto") || v.equals("plain") ? v : "brand";
	}

	public boolean isConfigured() {
		return !apiHost.isBlank() && !apiKey.isBlank();
	}

	/** Base URL of the web dashboard, derived from the API host unless overridden. */
	public String getDashboardBaseUrl() {
		if (!dashboardUrl.isBlank()) {
			return dashboardUrl.replaceAll("/+$", "");
		}
		try {
			URI uri = new URI(getApiBaseUrl());
			String host = uri.getHost() == null ? "" : uri.getHost();
			if (host.startsWith("api.")) {
				host = host.substring(4);
			}
			return uri.getScheme() + "://" + host;
		}
		catch (URISyntaxException e) {
			return apiHost;
		}
	}

	// ---------------------------------------------------------------- validation

	public static String normalizeHost(String host) {
		String h = host == null ? "" : host.trim().replaceAll("/+$", "");
		if (h.isEmpty()) {
			return "";
		}
		if (!h.contains("://")) {
			h = "https://" + h;
		}
		return h.endsWith("/v2") ? h : h + "/v2";
	}

	/** @return an error message, or empty when the host is acceptable. */
	public static Optional<String> validateHost(String host) {
		if (host == null || host.isBlank()) {
			return Optional.of("API host is required.");
		}
		try {
			URI uri = new URI(normalizeHost(host));
			String scheme = uri.getScheme();
			if (!"https".equals(scheme) && !"http".equals(scheme)) {
				return Optional.of("API host must start with https://");
			}
			if ("http".equals(scheme) && !Set.of("localhost", "127.0.0.1").contains(uri.getHost())) {
				return Optional.of("Plain http:// is only allowed for localhost.");
			}
			if (uri.getHost() == null) {
				return Optional.of("API host is not a valid URL.");
			}
		}
		catch (URISyntaxException e) {
			return Optional.of("API host is not a valid URL.");
		}
		return Optional.empty();
	}

	// ---------------------------------------------------------------- persistence

	public static Path settingsDirectory() {
		return Application.getUserSettingsDirectory().toPath().resolve("unknowncyber");
	}

	public static Path settingsFile() {
		return settingsDirectory().resolve("settings.json");
	}

	public static Path keyFile() {
		return settingsDirectory().resolve("api.key");
	}

	public static PluginSettings load() {
		PluginSettings s = new PluginSettings();
		Path file = settingsFile();
		if (Files.isRegularFile(file)) {
			try {
				JsonObject obj = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8))
						.getAsJsonObject();
				if (obj.has("apiHost")) {
					s.setApiHost(obj.get("apiHost").getAsString());
				}
				if (obj.has("verifyTls")) {
					s.setVerifyTls(obj.get("verifyTls").getAsBoolean());
				}
				if (obj.has("caBundle")) {
					s.setCaBundle(obj.get("caBundle").getAsString());
				}
				if (obj.has("dashboardUrl")) {
					s.setDashboardUrl(obj.get("dashboardUrl").getAsString());
				}
				if (obj.has("appearance")) {
					s.setAppearance(obj.get("appearance").getAsString());
				}
				if (obj.has("pollSeconds")) {
					s.setPollSeconds(obj.get("pollSeconds").getAsInt());
				}
			}
			catch (IOException | RuntimeException e) {
				Msg.warn(PluginSettings.class, "Could not read " + file + ": " + e.getMessage());
			}
		}
		String envHost = System.getenv(ENV_HOST);
		if (envHost != null && !envHost.isBlank()) {
			s.setApiHost(envHost);
		}
		String envCa = System.getenv(ENV_CA);
		if (envCa != null && !envCa.isBlank()) {
			s.setCaBundle(envCa);
		}
		String insecure = System.getenv(ENV_INSECURE);
		if (insecure != null && Set.of("1", "true", "yes").contains(insecure.toLowerCase())) {
			s.setVerifyTls(false);
		}
		String envKey = System.getenv(ENV_KEY);
		if (envKey != null && !envKey.isBlank()) {
			s.setApiKey(envKey);
			s.apiKeyFromEnvironment = true;
		}
		else {
			s.setApiKey(readKeyFile());
		}
		return s;
	}

	public void save() throws IOException {
		Path dir = settingsDirectory();
		Files.createDirectories(dir);
		JsonObject obj = new JsonObject();
		obj.addProperty("apiHost", apiHost);
		obj.addProperty("verifyTls", verifyTls);
		obj.addProperty("caBundle", caBundle);
		obj.addProperty("dashboardUrl", dashboardUrl);
		obj.addProperty("pollSeconds", pollSeconds);
		obj.addProperty("appearance", appearance);
		Path tmp = dir.resolve("settings.json.tmp");
		Files.writeString(tmp, GSON.toJson(obj), StandardCharsets.UTF_8);
		Files.move(tmp, settingsFile(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		if (!apiKeyFromEnvironment) {
			writeKeyFile(apiKey);
		}
	}

	private static String readKeyFile() {
		Path file = keyFile();
		if (!Files.isRegularFile(file)) {
			return "";
		}
		try {
			return Files.readString(file, StandardCharsets.UTF_8).trim();
		}
		catch (IOException e) {
			Msg.warn(PluginSettings.class, "Could not read " + file + ": " + e.getMessage());
			return "";
		}
	}

	/** @return true when the key file could be protected with owner-only permissions. */
	public static boolean keyFileIsProtected() {
		return keyFile().getFileSystem().supportedFileAttributeViews().contains("posix");
	}

	private static void writeKeyFile(String key) throws IOException {
		Path file = keyFile();
		if (key == null || key.isBlank()) {
			Files.deleteIfExists(file);
			return;
		}
		Files.createDirectories(file.getParent());
		Files.writeString(file, key + System.lineSeparator(), StandardCharsets.UTF_8);
		if (keyFileIsProtected()) {
			Set<PosixFilePermission> perms = EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);
			Files.setPosixFilePermissions(file, perms);
			Files.setPosixFilePermissions(file.getParent(),
				PosixFilePermissions.fromString("rwx------"));
		}
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof PluginSettings other)) {
			return false;
		}
		return apiHost.equals(other.apiHost) && apiKey.equals(other.apiKey) && verifyTls == other.verifyTls &&
			caBundle.equals(other.caBundle) && dashboardUrl.equals(other.dashboardUrl) &&
			pollSeconds == other.pollSeconds && appearance.equals(other.appearance);
	}

	@Override
	public int hashCode() {
		return Objects.hash(apiHost, apiKey, verifyTls, caBundle, dashboardUrl, pollSeconds, appearance);
	}
}
