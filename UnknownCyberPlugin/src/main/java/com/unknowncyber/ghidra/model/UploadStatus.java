package com.unknowncyber.ghidra.model;

import java.util.Map;

/** Processing status of an uploaded file. */
public record UploadStatus(String binaryId, String status, Map<String, String> pipeline, String createTime) {

	public boolean isFinished() {
		String s = status == null ? "" : status.toLowerCase();
		return s.equals("success") || s.equals("failure");
	}

	public static String pipelineLabel(String key) {
		return switch (key) {
			case "dashboard_report" -> "Label inference";
			case "dashboard_campaign" -> "Campaign";
			case "ioc_handler", "ioc_extract_handler" -> "IOC extraction";
			case "proc_hash_signatures" -> "YARA generation";
			case "variant_hash_signatures" -> "Variant signatures";
			case "reputation_handler" -> "Maliciousness";
			case "similarity_computation" -> "Similarity matching";
			case "srl_archive" -> "Archive extraction";
			case "srl_juice" -> "Genomic juicing";
			case "alt_juice_handler" -> "Disassembly juicing";
			case "srl_scanners" -> "AV scan report";
			case "srl_unpacker" -> "Unpacking";
			case "web_request_handler" -> "Filetype discovery";
			default -> key.replace('_', ' ');
		};
	}
}
