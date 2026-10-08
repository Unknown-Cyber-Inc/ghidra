package com.unknowncyber.ghidra.api;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import javax.ws.rs.client.ClientBuilder;

import org.glassfish.jersey.client.ClientConfig;
import org.glassfish.jersey.client.ClientProperties;
import org.glassfish.jersey.jackson.JacksonFeature;
import org.glassfish.jersey.media.multipart.MultiPartFeature;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.unknowncyber.ghidra.config.PluginSettings;
import com.unknowncyber.ghidra.model.AnalysisVersion;
import com.unknowncyber.ghidra.model.ContainingFile;
import com.unknowncyber.ghidra.model.FileInfo;
import com.unknowncyber.ghidra.model.FileMatch;
import com.unknowncyber.ghidra.model.Note;
import com.unknowncyber.ghidra.model.ProcedureCode;
import com.unknowncyber.ghidra.model.ProcedureRow;
import com.unknowncyber.ghidra.model.SimilarProcedure;
import com.unknowncyber.ghidra.model.Tag;
import com.unknowncyber.ghidra.model.UploadStatus;
import com.unknowncyber.magic.api.FilesApi;
import com.unknowncyber.magic.api.ProceduresApi;
import com.unknowncyber.magic.model.BlockSchema;
import com.unknowncyber.magic.model.EnvelopedFileGenomicsResponse200;
import com.unknowncyber.magic.model.EnvelopedFileList200;
import com.unknowncyber.magic.model.EnvelopedFileMatchResponseList200;
import com.unknowncyber.magic.model.EnvelopedFileUploadResponse200;
import com.unknowncyber.magic.model.EnvelopedFileUploadResponseList200;
import com.unknowncyber.magic.model.EnvelopedNamelessNoteList200;
import com.unknowncyber.magic.model.EnvelopedNote200;
import com.unknowncyber.magic.model.EnvelopedNote201;
import com.unknowncyber.magic.model.EnvelopedNoteList200;
import com.unknowncyber.magic.model.EnvelopedProcedureList200;
import com.unknowncyber.magic.model.EnvelopedProcedureResponse200;
import com.unknowncyber.magic.model.EnvelopedTagCreatedResponse200;
import com.unknowncyber.magic.model.EnvelopedTagCreatedResponse201;
import com.unknowncyber.magic.model.EnvelopedTagList200;
import com.unknowncyber.magic.model.EnvelopedTagResponseList200;
import com.unknowncyber.magic.model.ExtendedProcedureResponse;
import com.unknowncyber.magic.model.FileMatchResponse;
import com.unknowncyber.magic.model.NamelessNote;
import com.unknowncyber.magic.model.Procedure;
import com.unknowncyber.magic.model.ProcedureResponse;
import com.unknowncyber.magic.model.TagCreatedResponse;
import com.unknowncyber.magic.model.TagResponse;

import ghidra.util.Msg;
import io.swagger.client.ApiClient;
import io.swagger.client.auth.ApiKeyAuth;
import io.swagger.client.auth.Authentication;

/**
 * Typed, validated facade over the generated Unknown Cyber SDK.
 *
 * <ul>
 * <li>The API key is sent <b>only</b> in the {@code X-API-KEY} header. The generated client also
 * registers a query-string authentication scheme; it is explicitly disabled here so the key never
 * appears in URLs, proxy logs or server access logs.</li>
 * <li>TLS verification is on by default with an optional custom CA bundle.</li>
 * <li>Every request has connect/read timeouts.</li>
 * <li>PATCH endpoints and the file/children lookup use {@link HttpClient} directly because the
 * generated Jersey client cannot issue PATCH on modern JDKs and its {@code children} model does not
 * deserialise.</li>
 * <li>Every identifier that reaches a URL path is validated by {@link Hashes}.</li>
 * </ul>
 *
 * <p>All methods block and must be called off the Swing thread (see {@code ui.Async}).
 */
public final class MagicClient {

	public static final int PAGE_SIZE = 25;
	public static final float SIMILARITY_MIN = 0.7f;
	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
	private static final Duration READ_TIMEOUT = Duration.ofSeconds(120);
	private static final Duration UPLOAD_TIMEOUT = Duration.ofMinutes(15);
	private static final String USER_AGENT = "unknowncyber-ghidra-plugin";
	private static final String JSON_TYPE = "application/json";

	private final PluginSettings settings;
	private final String baseUrl;
	private final ApiClient apiClient;
	private final FilesApi files;
	private final ProceduresApi procedures;
	private final HttpClient http;

	public MagicClient(PluginSettings settings) throws ApiError {
		if (!settings.isConfigured()) {
			throw new ApiError("The Unknown Cyber plugin is not configured. Open Settings and enter the API host and key.");
		}
		this.settings = settings.copy();
		this.baseUrl = settings.getApiBaseUrl();
		SSLContext ssl = buildSslContext(settings);

		apiClient = new ApiClient();
		apiClient.setBasePath(baseUrl);
		apiClient.setUserAgent(USER_AGENT);
		apiClient.setApiKey(settings.getApiKey());
		// setApiKey() configures both the header and the query-string scheme; keep only the header.
		Authentication query = apiClient.getAuthentication("Api Key Query Authentication");
		if (query instanceof ApiKeyAuth queryAuth) {
			queryAuth.setApiKey(null);
		}
		apiClient.setConnectTimeout((int) CONNECT_TIMEOUT.toMillis());
		apiClient.setReadTimeout((int) READ_TIMEOUT.toMillis());
		apiClient.setHttpClient(buildJerseyClient(apiClient, ssl, settings.isVerifyTls()));
		files = new FilesApi(apiClient);
		procedures = new ProceduresApi(apiClient);

		HttpClient.Builder builder = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT)
				.followRedirects(HttpClient.Redirect.NEVER);
		if (ssl != null) {
			builder.sslContext(ssl);
		}
		http = builder.build();
	}

	public String getBaseUrl() {
		return baseUrl;
	}

	public String dashboardUrl(String binaryId) throws ApiError {
		return settings.getDashboardBaseUrl() + "/files/" + Hashes.requireHash(binaryId, "file hash");
	}

	// ------------------------------------------------------------------ TLS

	private static SSLContext buildSslContext(PluginSettings settings) throws ApiError {
		try {
			if (!settings.isVerifyTls()) {
				SSLContext ctx = SSLContext.getInstance("TLS");
				ctx.init(null, new TrustManager[] { new TrustAllManager() }, null);
				return ctx;
			}
			if (settings.getCaBundle().isBlank()) {
				return null; // JDK defaults
			}
			Path bundle = Path.of(settings.getCaBundle());
			if (!Files.isRegularFile(bundle)) {
				throw new ApiError("CA bundle not found: " + bundle);
			}
			CertificateFactory cf = CertificateFactory.getInstance("X.509");
			Collection<? extends Certificate> certs;
			try (InputStream in = Files.newInputStream(bundle)) {
				certs = cf.generateCertificates(in);
			}
			if (certs.isEmpty()) {
				throw new ApiError("CA bundle contains no certificates: " + bundle);
			}
			KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
			ks.load(null, null);
			int i = 0;
			for (Certificate c : certs) {
				ks.setCertificateEntry("unknowncyber-ca-" + (i++), c);
			}
			TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
			tmf.init(ks);
			SSLContext ctx = SSLContext.getInstance("TLS");
			ctx.init(null, tmf.getTrustManagers(), null);
			return ctx;
		}
		catch (ApiError e) {
			throw e;
		}
		catch (Exception e) {
			throw new ApiError("Could not initialise TLS: " + e.getMessage(), -1, false, e);
		}
	}

	private static javax.ws.rs.client.Client buildJerseyClient(ApiClient api, SSLContext ssl, boolean verify) {
		ClientConfig cfg = new ClientConfig();
		cfg.register(MultiPartFeature.class);
		cfg.register(api.getJSON());
		cfg.register(JacksonFeature.class);
		cfg.property(ClientProperties.CONNECT_TIMEOUT, (int) CONNECT_TIMEOUT.toMillis());
		cfg.property(ClientProperties.READ_TIMEOUT, (int) READ_TIMEOUT.toMillis());
		cfg.property(ClientProperties.FOLLOW_REDIRECTS, false);
		ClientBuilder b = ClientBuilder.newBuilder().withConfig(cfg);
		if (ssl != null) {
			b.sslContext(ssl);
		}
		if (!verify) {
			b.hostnameVerifier((host, session) -> true);
		}
		return b.build();
	}

	/** Only used when the user explicitly disables verification in Settings. */
	private static final class TrustAllManager implements X509TrustManager {
		@Override
		public void checkClientTrusted(X509Certificate[] chain, String authType) {
		}

		@Override
		public void checkServerTrusted(X509Certificate[] chain, String authType) {
		}

		@Override
		public X509Certificate[] getAcceptedIssuers() {
			return new X509Certificate[0];
		}
	}

	// ------------------------------------------------------------------ raw HTTP (GET / PATCH)

	private JsonObject raw(String method, String path, Map<String, String> query, JsonObject body, Duration timeout)
			throws ApiError {
		StringBuilder url = new StringBuilder(baseUrl).append(path);
		Map<String, String> q = new LinkedHashMap<>();
		q.put("no_links", "true");
		q.putAll(query);
		url.append('?');
		boolean first = true;
		for (Map.Entry<String, String> e : q.entrySet()) {
			if (!first) {
				url.append('&');
			}
			first = false;
			url.append(URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)).append('=')
					.append(URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8));
		}
		HttpRequest.Builder rb = HttpRequest.newBuilder(URI.create(url.toString())).timeout(timeout)
				.header("Accept", JSON_TYPE).header("User-Agent", USER_AGENT)
				.header("X-API-KEY", settings.getApiKey());
		if (body == null) {
			rb.method(method, HttpRequest.BodyPublishers.noBody());
		}
		else {
			rb.header("Content-Type", JSON_TYPE)
					.method(method, HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
		}
		HttpResponse<String> resp;
		try {
			resp = http.send(rb.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		}
		catch (IOException e) {
			throw ApiError.from(e, baseUrl);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new ApiError("Request interrupted.");
		}
		if (resp.statusCode() / 100 != 2) {
			throw ApiError.fromStatus(resp.statusCode(), resp.body(), null);
		}
		String text = resp.body();
		if (text == null || text.isBlank()) {
			return new JsonObject();
		}
		try {
			JsonElement parsed = JsonParser.parseString(text);
			return parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
		}
		catch (RuntimeException e) {
			throw new ApiError("The server returned a non-JSON response.");
		}
	}

	private <T> T call(SdkCall<T> c) throws ApiError {
		try {
			return c.run();
		}
		catch (ApiError e) {
			throw e;
		}
		catch (Exception e) {
			throw ApiError.from(e, baseUrl);
		}
	}

	@FunctionalInterface
	private interface SdkCall<T> {
		T run() throws Exception;
	}

	// ------------------------------------------------------------------ connectivity

	/** Cheap authenticated request; a 404 for the probe hash still proves host + key work. */
	public void ping() throws ApiError {
		try {
			raw("GET", "/files/ff9790d7902fea4c910b182f6e0b00221a40d616/", Map.of("read_mask", "sha1"), null,
				READ_TIMEOUT);
		}
		catch (ApiError e) {
			if (!e.isNotFound()) {
				throw e;
			}
		}
	}

	// ------------------------------------------------------------------ files

	/** @return the file record, or empty when the server does not know the hash. */
	public Optional<FileInfo> getFile(String binaryId, boolean withChildren) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		Map<String, String> q = new LinkedHashMap<>();
		q.put("read_mask", "sha1,md5,sha256,status,filename,pipeline,create_time" + (withChildren ? ",children.*" : ""));
		if (withChildren) {
			q.put("expand_mask", "children");
		}
		JsonObject resp;
		try {
			resp = raw("GET", "/files/" + id + "/", q, null, READ_TIMEOUT);
		}
		catch (ApiError e) {
			if (e.isNotFound()) {
				return Optional.empty();
			}
			throw e;
		}
		JsonObject res = obj(resp, "resource");
		return Optional.of(new FileInfo(str(res, "sha1").toLowerCase(Locale.ROOT), str(res, "md5").toLowerCase(Locale.ROOT),
			str(res, "sha256").toLowerCase(Locale.ROOT), str(res, "status"), str(res, "filename"),
			pipeline(res.get("pipeline")), str(res, "create_time"), children(res.get("children"))));
	}

	public UploadStatus uploadStatus(String binaryId) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		JsonObject resp = raw("GET", "/files/" + id + "/", Map.of("read_mask", "status,pipeline,sha1,create_time"), null,
			READ_TIMEOUT);
		JsonObject res = obj(resp, "resource");
		String sha1 = str(res, "sha1");
		return new UploadStatus(sha1.isEmpty() ? id : sha1.toLowerCase(Locale.ROOT), str(res, "status").isEmpty() ? "unknown" : str(res, "status"),
			pipeline(res.get("pipeline")), str(res, "create_time"));
	}

	/**
	 * Upload the original binary.
	 *
	 * @param archBits 32 or 64 when known (passed as an analysis hint), anything else to omit
	 * @return the server-side sha1
	 */
	public String uploadBinary(File file, boolean skipUnpack, int archBits) throws ApiError {
		if (file == null || !file.isFile()) {
			throw new ApiError("The original binary is not available on disk.");
		}
		Boolean use32 = archBits == 32 ? Boolean.TRUE : null;
		Boolean use64 = archBits == 64 ? Boolean.TRUE : null;
		return call(() -> {
			EnvelopedFileUploadResponseList200 resp = files.uploadFile(List.of(file), "", List.of(), List.of(), "json",
				false, false, "", true, false, false, false, false, false, skipUnpack, false, use32, use64);
			if (resp.getResources() == null || resp.getResources().isEmpty()) {
				throw new ApiError("The server accepted the upload but returned no file record.");
			}
			return Objects.requireNonNullElse(resp.getResources().get(0).getSha1(), "").toLowerCase(Locale.ROOT);
		});
	}

	/** Upload a disassembly archive. @return the server-side sha1 of the container record. */
	public String uploadDisassembly(File zip) throws ApiError {
		return call(() -> {
			EnvelopedFileUploadResponse200 resp = files.uploadDisassembly(zip, "json", false, false, "", true, false,
				false);
			String sha1 = resp.getResource() == null ? null : resp.getResource().getSha1();
			if (sha1 == null || sha1.isBlank()) {
				throw new ApiError("The server accepted the disassembly but returned no file record.");
			}
			return sha1.toLowerCase(Locale.ROOT);
		});
	}

	public List<FileMatch> listFileMatches(String binaryId, int page) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		return call(() -> {
			EnvelopedFileMatchResponseList200 resp = files.listFileMatches(id, "json", false, false, "", true, false,
				Math.max(1, page), PAGE_SIZE, 0, "sha1,filename", "matches", 1.0f, SIMILARITY_MIN);
			List<FileMatch> out = new ArrayList<>();
			for (FileMatchResponse m : nullSafe(resp.getResources())) {
				out.add(new FileMatch(lower(m.getSha1()), m.getMaxSimilarity() == null ? 0 : m.getMaxSimilarity(),
					m.getFilename() == null ? "" : m.getFilename()));
			}
			return out;
		});
	}

	public List<Note> listFileNotes(String binaryId) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		return call(() -> {
			EnvelopedNoteList200 resp = files.listFileNotes(id, "json", false, false, "", true, false);
			List<Note> out = new ArrayList<>();
			for (com.unknowncyber.magic.model.Note n : nullSafe(resp.getResources())) {
				out.add(new Note(n.getId(), n.getNote(), n.getUsername(), n.getCreateTime()));
			}
			return out;
		});
	}

	public Note createFileNote(String binaryId, String text) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		String body = Hashes.requireText(text, 20000);
		return call(() -> {
			EnvelopedNote201 resp = files.createFileNote(body, false, id, "json", false, false, "", true, false, false);
			com.unknowncyber.magic.model.Note n = resp.getResource();
			return new Note(n.getId(), n.getNote(), n.getUsername(), n.getCreateTime());
		});
	}

	public void updateFileNote(String binaryId, String noteId, String text) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		String nid = Hashes.requireId(noteId, "note id");
		JsonObject body = new JsonObject();
		body.addProperty("note", Hashes.requireText(text, 20000));
		raw("PATCH", "/files/" + id + "/notes/" + nid + "/", Map.of("update_mask", "note"), body, READ_TIMEOUT);
	}

	public void deleteFileNote(String binaryId, String noteId) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		String nid = Hashes.requireId(noteId, "note id");
		call(() -> {
			files.deleteFileNote(id, nid, "json", false, false, "", true, false, true);
			return null;
		});
	}

	public List<Tag> listFileTags(String binaryId) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		return call(() -> {
			EnvelopedTagResponseList200 resp = files.listFileTags(id, "json", false, false, "", true, false, "tags");
			List<Tag> out = new ArrayList<>();
			for (TagResponse t : nullSafe(resp.getResources())) {
				out.add(new Tag(t.getId(), t.getName(), t.getUsername(), t.getCreateTime(), t.getColor()));
			}
			return out;
		});
	}

	public Tag createFileTag(String binaryId, String name) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		String tagName = Hashes.requireText(name, 128);
		return call(() -> {
			EnvelopedTagCreatedResponse200 resp = files.createFileTag(id, tagName, null, "json", false, false, "", true,
				false, false);
			TagCreatedResponse t = resp.getResource();
			return new Tag(t.getId(), t.getName(), t.getUsername(), t.getCreateTime(), t.getColor());
		});
	}

	public void deleteFileTag(String binaryId, String tagId) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		String tid = Hashes.requireId(tagId, "tag id");
		call(() -> {
			files.removeFileTag(id, tid, "json", false, false, "", true, false, true);
			return null;
		});
	}

	// ------------------------------------------------------------------ procedures (per file)

	public List<ProcedureRow> listProcedures(String binaryId) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		return call(() -> {
			EnvelopedFileGenomicsResponse200 resp = files.listFileGenomics(id, "json", false, false, "", true, false, 1,
				0, 0, "*", false, "start_ea");
			List<ProcedureRow> out = new ArrayList<>();
			if (resp.getResource() == null) {
				return out;
			}
			for (ExtendedProcedureResponse p : nullSafe(resp.getResource().getProcedures())) {
				out.add(new ProcedureRow(lower(p.getStartEA()), nz(p.getProcedureName()), nz(p.getHardHash()),
					p.getBinaryId() == null ? id : lower(p.getBinaryId()), nz(p.getOccurrenceCount()),
					nz(p.getBlockCount()), nz(p.getCodeCount()), nz(p.getStatus()), size(p.getNotes()),
					size(p.getTags()), nullSafe(p.getStrings()), nullSafe(p.getApiCalls())));
			}
			return out;
		});
	}

	public ProcedureCode getProcedureCode(String binaryId, String rva) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		String r = Hashes.requireRva(rva);
		return call(() -> {
			EnvelopedProcedureResponse200 resp = files.listFileProcedureGenomics(id, r, "json", false, false, "", true,
				false);
			ProcedureResponse proc = resp.getResource();
			List<List<String>> blocks = new ArrayList<>();
			if (proc != null) {
				for (BlockSchema b : nullSafe(proc.getBlocks())) {
					blocks.add(nullSafe(b.getCode()));
				}
			}
			return new ProcedureCode(proc == null || proc.getBinaryId() == null ? id : lower(proc.getBinaryId()),
				proc == null || proc.getStartEA() == null ? r : lower(proc.getStartEA()),
				proc == null ? "" : nz(proc.getProcedureName()), blocks);
		});
	}

	public void renameProcedure(String binaryId, String rva, String name) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		String r = Hashes.requireRva(rva);
		JsonObject body = new JsonObject();
		body.addProperty("procedure_name", Hashes.requireText(name, 256));
		raw("PATCH", "/files/" + id + "/genomics/" + r + "/", Map.of("update_mask", "procedure_name"), body,
			READ_TIMEOUT);
	}

	public List<SimilarProcedure> listSimilarProcedures(String binaryId, String rva) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		String r = Hashes.requireRva(rva);
		return call(() -> {
			EnvelopedProcedureList200 resp = files.listProcedureSimilarities(id, r, "json", false, false, "", true,
				false, 1, 0, 0, "block_count,code_count,binary_id,start_ea", 1.0f, "semantic_similarity",
				SIMILARITY_MIN);
			List<SimilarProcedure> out = new ArrayList<>();
			for (Procedure p : nullSafe(resp.getResources())) {
				out.add(new SimilarProcedure(lower(p.getBinaryId()), lower(p.getStartEa()), nz(p.getBlockCount()),
					nz(p.getCodeCount())));
			}
			return out;
		});
	}

	public List<Note> listProcedureNotes(String binaryId, String rva) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		String r = Hashes.requireRva(rva);
		return call(() -> {
			EnvelopedNoteList200 resp = files.listProcedureGenomicsNotes(id, r, "json", false, false, "", true, false);
			List<Note> out = new ArrayList<>();
			for (com.unknowncyber.magic.model.Note n : nullSafe(resp.getResources())) {
				out.add(new Note(n.getId(), n.getNote(), n.getUsername(), n.getCreateTime()));
			}
			return out;
		});
	}

	public Note createProcedureNote(String binaryId, String rva, String text) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		String r = Hashes.requireRva(rva);
		String body = Hashes.requireText(text, 20000);
		return call(() -> {
			EnvelopedNote200 resp = files.createProcedureGenomicsNote(body, false, id, r, "json", false, false, "",
				true, false);
			com.unknowncyber.magic.model.Note n = resp.getResource();
			return new Note(n.getId(), n.getNote(), n.getUsername(), n.getCreateTime());
		});
	}

	public void updateProcedureNote(String binaryId, String rva, String noteId, String text) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		String r = Hashes.requireRva(rva);
		String nid = Hashes.requireId(noteId, "note id");
		JsonObject body = new JsonObject();
		body.addProperty("note", Hashes.requireText(text, 20000));
		raw("PATCH", "/files/" + id + "/genomics/" + r + "/notes/" + nid + "/", Map.of("update_mask", "note"), body,
			READ_TIMEOUT);
	}

	public void deleteProcedureNote(String binaryId, String rva, String noteId) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		String r = Hashes.requireRva(rva);
		String nid = Hashes.requireId(noteId, "note id");
		call(() -> {
			files.deleteProcedureGenomicsNote(id, r, nid, "json", false, false, "", true, false, true);
			return null;
		});
	}

	public List<Tag> listProcedureTags(String binaryId, String rva) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		String r = Hashes.requireRva(rva);
		return call(() -> {
			EnvelopedTagResponseList200 resp = files.listProcedureGenomicsTags(id, r, "json", false, false, "", true,
				false);
			List<Tag> out = new ArrayList<>();
			for (TagResponse t : nullSafe(resp.getResources())) {
				out.add(new Tag(t.getId(), t.getName(), t.getUsername(), t.getCreateTime(), t.getColor()));
			}
			return out;
		});
	}

	public Tag createProcedureTag(String binaryId, String rva, String name) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		String r = Hashes.requireRva(rva);
		String tagName = Hashes.requireText(name, 128);
		return call(() -> {
			EnvelopedTagCreatedResponse200 resp = files.createProcedureGenomicsTag(tagName, id, r, "json", false, false,
				"", true, false, false);
			TagCreatedResponse t = resp.getResource();
			return new Tag(t.getId(), t.getName(), t.getUsername(), t.getCreateTime(), t.getColor());
		});
	}

	public void deleteProcedureTag(String binaryId, String rva, String tagId) throws ApiError {
		String id = Hashes.requireHash(binaryId, "file hash");
		String r = Hashes.requireRva(rva);
		String tid = Hashes.requireId(tagId, "tag id");
		call(() -> {
			files.deleteProcedureGenomicsTagById(id, r, tid, "json", false, false, "", true, false, true);
			return null;
		});
	}

	// ------------------------------------------------------------------ procedure groups (hard hash)

	public List<ContainingFile> listGroupFiles(String hardHash) throws ApiError {
		String h = Hashes.requireHash(hardHash, "procedure hash");
		return call(() -> {
			EnvelopedFileList200 resp = procedures.listProcedureFiles(h, "json", false, false, "", true, false, 1, 0, 0,
				"_default", "files");
			List<ContainingFile> out = new ArrayList<>();
			for (com.unknowncyber.magic.model.File f : nullSafe(resp.getResources())) {
				out.add(new ContainingFile(lower(f.getSha1()), f.getFilename() == null ? "" : f.getFilename()));
			}
			return out;
		});
	}

	public List<Note> listGroupNotes(String hardHash) throws ApiError {
		String h = Hashes.requireHash(hardHash, "procedure hash");
		return call(() -> {
			EnvelopedNamelessNoteList200 resp = procedures.listProcedureNotes(h, "json", false, false, "", true, false,
				"notes");
			List<Note> out = new ArrayList<>();
			for (NamelessNote n : nullSafe(resp.getResources())) {
				out.add(new Note(n.getId(), n.getNote(), "", n.getCreateTime()));
			}
			return out;
		});
	}

	public Note createGroupNote(String hardHash, String text) throws ApiError {
		String h = Hashes.requireHash(hardHash, "procedure hash");
		String body = Hashes.requireText(text, 20000);
		return call(() -> {
			EnvelopedNote200 resp = procedures.createProcedureNote(body, false, h, "json", false, false, "", true, false,
				false);
			com.unknowncyber.magic.model.Note n = resp.getResource();
			return new Note(n.getId(), n.getNote(), n.getUsername(), n.getCreateTime());
		});
	}

	public void updateGroupNote(String hardHash, String noteId, String text) throws ApiError {
		String h = Hashes.requireHash(hardHash, "procedure hash");
		String nid = Hashes.requireId(noteId, "note id");
		JsonObject body = new JsonObject();
		body.addProperty("note", Hashes.requireText(text, 20000));
		raw("PATCH", "/procedures/" + h + "/notes/" + nid + "/", Map.of("update_mask", "note"), body, READ_TIMEOUT);
	}

	public void deleteGroupNote(String hardHash, String noteId) throws ApiError {
		String h = Hashes.requireHash(hardHash, "procedure hash");
		String nid = Hashes.requireId(noteId, "note id");
		call(() -> {
			procedures.deleteProcedureNote(h, nid, "json", false, false, "", true, false, true);
			return null;
		});
	}

	public List<Tag> listGroupTags(String hardHash) throws ApiError {
		String h = Hashes.requireHash(hardHash, "procedure hash");
		return call(() -> {
			EnvelopedTagList200 resp = procedures.listProcedureTags(h, "json", false, false, "", true, false, "tags", "");
			List<Tag> out = new ArrayList<>();
			for (com.unknowncyber.magic.model.Tag t : nullSafe(resp.getResources())) {
				out.add(new Tag(t.getId(), t.getName(), t.getUsername(), t.getCreateTime(), t.getColor()));
			}
			return out;
		});
	}

	public Tag createGroupTag(String hardHash, String name) throws ApiError {
		String h = Hashes.requireHash(hardHash, "procedure hash");
		String tagName = Hashes.requireText(name, 128);
		return call(() -> {
			EnvelopedTagCreatedResponse201 resp = procedures.addProcedureTag(h, tagName, null, "json", false, false, "",
				true, false, false);
			TagCreatedResponse t = resp.getResource();
			return new Tag(t.getId(), t.getName(), t.getUsername(), t.getCreateTime(), t.getColor());
		});
	}

	public void deleteGroupTag(String hardHash, String tagId) throws ApiError {
		String h = Hashes.requireHash(hardHash, "procedure hash");
		String tid = Hashes.requireId(tagId, "tag id");
		call(() -> {
			procedures.deleteProcedureTag(h, tid, "json", false, false, "", true, false, true);
			return null;
		});
	}

	// ------------------------------------------------------------------ JSON helpers

	private static JsonObject obj(JsonObject parent, String key) {
		JsonElement el = parent == null ? null : parent.get(key);
		return el != null && el.isJsonObject() ? el.getAsJsonObject() : new JsonObject();
	}

	private static String str(JsonObject obj, String key) {
		JsonElement el = obj == null ? null : obj.get(key);
		if (el == null || el.isJsonNull()) {
			return "";
		}
		return el.isJsonPrimitive() ? el.getAsString() : el.toString();
	}

	private static Map<String, String> pipeline(JsonElement el) {
		Map<String, String> out = new LinkedHashMap<>();
		if (el != null && el.isJsonObject()) {
			for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
				if (e.getValue() != null && !e.getValue().isJsonNull() && e.getValue().isJsonPrimitive()) {
					String v = e.getValue().getAsString();
					if (!v.isBlank()) {
						out.put(e.getKey(), v);
					}
				}
			}
		}
		return out;
	}

	/**
	 * Map expanded {@code children} to selectable versions. Only processed disassembly/IDB contents
	 * ({@code service_data.type == "disasm-contents"}) are listed, matching what the server produces for
	 * disassembly uploads.
	 */
	private static List<AnalysisVersion> children(JsonElement el) {
		List<AnalysisVersion> out = new ArrayList<>();
		if (el == null || !el.isJsonArray()) {
			return out;
		}
		JsonArray arr = el.getAsJsonArray();
		for (JsonElement child : arr) {
			if (!child.isJsonObject()) {
				continue;
			}
			JsonObject c = child.getAsJsonObject();
			String sha1 = str(c, "sha1").toLowerCase(Locale.ROOT);
			String service = str(c, "service_name");
			JsonObject data = obj(c, "service_data");
			String type = str(data, "type");
			String time = str(data, "time");
			if (sha1.isEmpty() || !"disasm-contents".equals(type) ||
				!(service.equals("alt_juice_handler") || service.equals("webRequestHandler"))) {
				continue;
			}
			out.add(new AnalysisVersion(time.isEmpty() ? sha1.substring(0, 12) : time, sha1, "content", time));
		}
		out.sort((a, b) -> a.timestamp().compareTo(b.timestamp()));
		return out;
	}

	private static <T> List<T> nullSafe(List<T> list) {
		return list == null ? Collections.emptyList() : list;
	}

	private static String nz(String s) {
		return s == null ? "" : s;
	}

	private static int nz(Integer i) {
		return i == null ? 0 : i;
	}

	private static int size(List<?> l) {
		return l == null ? 0 : l.size();
	}

	private static String lower(String s) {
		return s == null ? "" : s.toLowerCase(Locale.ROOT);
	}
}
