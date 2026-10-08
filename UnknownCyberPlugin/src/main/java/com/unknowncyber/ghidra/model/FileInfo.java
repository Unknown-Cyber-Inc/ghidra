package com.unknowncyber.ghidra.model;

import java.util.List;
import java.util.Map;

/** Server-side view of a file. */
public record FileInfo(String sha1, String md5, String sha256, String status, String filename,
		Map<String, String> pipeline, String createTime, List<AnalysisVersion> children) {
}
