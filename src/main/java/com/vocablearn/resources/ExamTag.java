package com.vocablearn.resources;

import java.util.Locale;

/** Kaynakların gösterildiği sınav sekmeleri. "Hepsi" bir sekme değil, filtresizliktir. */
public enum ExamTag {
	YDS("YDS"),
	YOKDIL("YÖKDİL"),
	YDT("YDT"),
	HARICI("Harici kaynak");

	private final String label;

	ExamTag(String label) {
		this.label = label;
	}

	public String label() {
		return label;
	}

	/** Bir çıkmış soru etiketinden ("2025 Mart YDS", "2026 YÖKDİL Fen") sınavı bulur; bulamazsa null. */
	public static ExamTag fromExamLabel(String examLabel) {
		if (examLabel == null) {
			return null;
		}
		String u = examLabel.toUpperCase(Locale.ROOT);
		if (u.contains("YÖKDİL") || u.contains("YOKDIL") || u.contains("YÖKDIL")) {
			return YOKDIL;
		}
		if (u.contains("YDT")) {
			return YDT;
		}
		if (u.contains("YDS")) {
			return YDS;
		}
		return null;
	}

	public static ExamTag parse(String value) {
		if (value == null || value.isBlank()) {
			return HARICI;
		}
		try {
			return valueOf(value.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
}
