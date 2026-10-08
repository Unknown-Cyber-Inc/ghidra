package com.unknowncyber.ghidra.export;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import ghidra.framework.Application;
import ghidra.program.model.address.Address;
import ghidra.program.model.block.BasicBlockModel;
import ghidra.program.model.block.CodeBlock;
import ghidra.program.model.block.CodeBlockIterator;
import ghidra.program.model.block.CodeBlockReferenceIterator;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.InstructionIterator;
import ghidra.program.model.listing.Program;
import ghidra.program.model.mem.MemoryBlock;
import ghidra.program.model.symbol.ExternalReference;
import ghidra.util.exception.CancelledException;
import ghidra.util.task.TaskMonitor;

/**
 * Builds the archive consumed by {@code POST /files/disassembly}:
 *
 * <pre>
 * &lt;sha1&gt;.zip
 *   binary.json
 *   procedures/&lt;startEA&gt;.json
 * </pre>
 *
 * <p>The archive layout and field semantics are unchanged from earlier plugin versions. What changed:
 * the export writes into a private temporary directory (never a shared, predictable path), streams
 * JSON instead of building giant strings, supports cancellation through the {@link TaskMonitor} and
 * is read-only with respect to the program.
 */
public final class DisassemblyExporter {

	private static final Gson GSON = new Gson();

	/** Result of a successful export; call {@link #cleanup()} after the upload. */
	public record ExportResult(Path zipFile, Path workDir, int procedureCount) {
		public void cleanup() {
			deleteRecursively(workDir);
		}
	}

	public static class ExportException extends Exception {
		private static final long serialVersionUID = 1L;

		public ExportException(String message) {
			super(message);
		}

		public ExportException(String message, Throwable cause) {
			super(message, cause);
		}
	}

	private DisassemblyExporter() {
	}

	/**
	 * @param program the analysed program
	 * @param originalBinary the executable on disk (needed for its sha1/sha512)
	 * @param monitor progress + cancellation
	 */
	public static ExportResult export(Program program, Path originalBinary, TaskMonitor monitor)
			throws ExportException, CancelledException {
		if (originalBinary == null || !Files.isRegularFile(originalBinary)) {
			throw new ExportException("The original binary is not available at\n" + originalBinary +
				"\n\nPlace it at that path, or re-import the file, to upload a disassembly.");
		}
		Path workDir;
		try {
			workDir = Files.createTempDirectory("unknowncyber-");
		}
		catch (IOException e) {
			throw new ExportException("Could not create a temporary directory: " + e.getMessage(), e);
		}
		try {
			return doExport(program, originalBinary, workDir, monitor);
		}
		catch (ExportException | CancelledException e) {
			deleteRecursively(workDir);
			throw e;
		}
		catch (RuntimeException e) {
			deleteRecursively(workDir);
			throw new ExportException("Export failed: " + e.getMessage(), e);
		}
	}

	private static ExportResult doExport(Program program, Path originalBinary, Path workDir, TaskMonitor monitor)
			throws ExportException, CancelledException {
		monitor.setMessage("Hashing original binary…");
		Map<String, String> hashes = hashFile(originalBinary);

		Path procDir = workDir.resolve("procedures");
		try {
			Files.createDirectory(procDir);
		}
		catch (IOException e) {
			throw new ExportException("Could not create " + procDir, e);
		}

		BasicBlockModel blockModel = new BasicBlockModel(program);
		List<Function> functions = new ArrayList<>();
		program.getFunctionManager().getFunctions(true).forEach(functions::add);
		monitor.initialize(functions.size());

		MessageDigest sha1Bytes = newDigest("SHA-1");
		StringBuilder byteText = new StringBuilder(); // space separated hex of every instruction byte
		int count = 0;
		for (Function f : functions) {
			monitor.checkCancelled();
			monitor.setMessage("Exporting " + f.getName() + " @ " + f.getEntryPoint());
			JsonObject proc = exportFunction(program, blockModel, f, byteText, monitor);
			Path file = procDir.resolve(f.getBody().getMinAddress().toString() + ".json");
			writeJson(file, proc);
			count++;
			monitor.incrementProgress(1);
		}

		String byteString = byteText.toString().trim();
		sha1Bytes.update(byteString.getBytes(StandardCharsets.US_ASCII));

		JsonObject binary = new JsonObject();
		binary.addProperty("image_base", AddressText.toDecimal(program.getImageBase()));
		binary.addProperty("md5", lower(program.getExecutableMD5()));
		binary.addProperty("sha1", hashes.get("SHA-1"));
		binary.addProperty("sha256", lower(program.getExecutableSHA256()));
		binary.addProperty("sha512", hashes.get("SHA-512"));
		binary.addProperty("unix_filetype", program.getExecutableFormat());
		binary.addProperty("version", Application.getApplicationVersion());
		binary.addProperty("disassembler", "ghidra");
		int bits = architectureBits(program);
		binary.addProperty("use_32", bits == 32);
		binary.addProperty("use_64", bits == 64);
		binary.addProperty("filename", originalBinary.getFileName().toString());
		binary.addProperty("byte_data",
			Base64.getEncoder().encodeToString(byteString.getBytes(StandardCharsets.US_ASCII)));
		writeJson(workDir.resolve("binary.json"), binary);

		Path zip = workDir.resolve(hashes.get("SHA-1") + ".zip");
		monitor.setMessage("Compressing…");
		writeZip(zip, workDir.resolve("binary.json"), procDir);
		return new ExportResult(zip, workDir, count);
	}

	private static JsonObject exportFunction(Program program, BasicBlockModel blockModel, Function f,
			StringBuilder byteText, TaskMonitor monitor) throws CancelledException {
		JsonArray blocks = new JsonArray();
		JsonObject cfg = new JsonObject();
		JsonArray apiCalls = new JsonArray();

		CodeBlockIterator blockIterator = blockModel.getCodeBlocksContaining(f.getBody(), monitor);
		while (blockIterator.hasNext()) {
			monitor.checkCancelled();
			CodeBlock block = blockIterator.next();
			JsonArray lines = new JsonArray();
			InstructionIterator instructions = program.getListing().getInstructions(block, true);
			while (instructions.hasNext()) {
				Instruction insn = instructions.next();
				String bytes = hexBytes(insn);
				if (!bytes.isEmpty()) {
					byteText.append(' ').append(bytes);
				}
				List<String> operands = new ArrayList<>();
				String apiCallName = null;
				boolean isCall = false;
				for (int i = 0; i < insn.getNumOperands(); i++) {
					String text = insn.getDefaultOperandRepresentation(i);
					if (text == null || text.isEmpty()) {
						continue;
					}
					ExternalReference ext = insn.getExternalReference(i);
					if (ext != null) {
						apiCallName = ext.getLabel();
						isCall = true;
						apiCalls.add(ext.getLabel());
					}
					operands.add(text.toLowerCase(Locale.ROOT));
				}
				String mnemonic = Prolog.cleanMnemonic(insn.getMnemonicString());
				JsonObject line = new JsonObject();
				line.addProperty("startEA", AddressText.toDecimal(insn.getMinAddress()));
				line.addProperty("endEA", AddressText.toDecimal(insn.getMaxAddress()));
				line.addProperty("type", "code");
				line.addProperty("bytes", bytes);
				line.addProperty("mnem", mnemonic);
				JsonArray ops = new JsonArray();
				operands.forEach(ops::add);
				line.add("operands", ops);
				line.addProperty("prolog_format", Prolog.formatInstruction(mnemonic, operands));
				line.addProperty("api_call_name", apiCallName);
				line.addProperty("is_call", isCall);
				lines.add(line);
			}
			JsonObject blockJson = new JsonObject();
			blockJson.addProperty("startEA", AddressText.toDecimal(block.getMinAddress()));
			blockJson.addProperty("endEA", AddressText.toDecimal(block.getMaxAddress()));
			blockJson.add("lines", lines);
			blocks.add(blockJson);

			JsonArray destinations = new JsonArray();
			CodeBlockReferenceIterator dests = block.getDestinations(monitor);
			while (dests.hasNext()) {
				destinations.add("0x" + AddressText.cleanAddress(dests.next().getDestinationAddress()));
			}
			cfg.add("0x" + AddressText.cleanAddress(block.getMinAddress()), destinations);
		}

		Address min = f.getBody().getMinAddress();
		MemoryBlock memBlock = program.getMemory().getBlock(min);
		JsonObject proc = new JsonObject();
		proc.add("blocks", blocks);
		proc.addProperty("is_library", f.isExternal() ? 128 : 0);
		proc.addProperty("is_thunk", f.isThunk() ? 128 : 0);
		proc.addProperty("startEA", AddressText.toDecimal(min));
		proc.addProperty("endEA", AddressText.toDecimal(f.getBody().getMaxAddress()));
		proc.addProperty("procedure_name", f.getName());
		proc.addProperty("segment_name", memBlock == null ? "" : memBlock.getName());
		proc.add("strings", new JsonArray());
		proc.add("api_calls", apiCalls);
		proc.add("cfg", cfg);
		return proc;
	}

	// ---------------------------------------------------------------- helpers

	public static int architectureBits(Program program) {
		int pointer = program.getLanguage().getDefaultSpace().getPointerSize();
		return pointer == 4 ? 32 : pointer == 8 ? 64 : -1;
	}

	private static String hexBytes(Instruction insn) {
		try {
			byte[] bytes = insn.getBytes();
			HexFormat hex = HexFormat.of().withDelimiter(" ");
			return hex.formatHex(bytes);
		}
		catch (Exception e) {
			return "";
		}
	}

	private static Map<String, String> hashFile(Path file) throws ExportException {
		MessageDigest sha1 = newDigest("SHA-1");
		MessageDigest sha512 = newDigest("SHA-512");
		try (var in = Files.newInputStream(file)) {
			byte[] buf = new byte[1 << 20];
			int n;
			while ((n = in.read(buf)) > 0) {
				sha1.update(buf, 0, n);
				sha512.update(buf, 0, n);
			}
		}
		catch (IOException e) {
			throw new ExportException("Could not read " + file + ": " + e.getMessage(), e);
		}
		Map<String, String> out = new LinkedHashMap<>();
		out.put("SHA-1", HexFormat.of().formatHex(sha1.digest()));
		out.put("SHA-512", HexFormat.of().formatHex(sha512.digest()));
		return out;
	}

	private static MessageDigest newDigest(String algorithm) {
		try {
			return MessageDigest.getInstance(algorithm);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void writeJson(Path file, JsonObject obj) throws ExportException {
		try {
			Files.writeString(file, GSON.toJson(obj), StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new ExportException("Could not write " + file + ": " + e.getMessage(), e);
		}
	}

	private static void writeZip(Path zip, Path binaryJson, Path procDir) throws ExportException {
		try (OutputStream os = Files.newOutputStream(zip); ZipOutputStream zos = new ZipOutputStream(os)) {
			zos.putNextEntry(new ZipEntry("binary.json"));
			Files.copy(binaryJson, zos);
			zos.closeEntry();
			List<Path> procs;
			try (Stream<Path> s = Files.list(procDir)) {
				procs = s.sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
			}
			for (Path p : procs) {
				zos.putNextEntry(new ZipEntry("procedures/" + p.getFileName()));
				Files.copy(p, zos);
				zos.closeEntry();
			}
		}
		catch (IOException e) {
			throw new ExportException("Could not create " + zip + ": " + e.getMessage(), e);
		}
	}

	static void deleteRecursively(Path dir) {
		if (dir == null || !Files.exists(dir)) {
			return;
		}
		try (Stream<Path> walk = Files.walk(dir)) {
			walk.sorted(Comparator.reverseOrder()).forEach(p -> {
				try {
					Files.deleteIfExists(p);
				}
				catch (IOException ignored) {
					// best effort
				}
			});
		}
		catch (IOException ignored) {
			// best effort
		}
	}

	private static String lower(String s) {
		return s == null ? "" : s.toLowerCase(Locale.ROOT);
	}
}
