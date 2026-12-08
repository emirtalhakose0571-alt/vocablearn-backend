package com.vocablearn.resources;

import java.util.List;

/**
 * Kaynak listesindeki bir satır. Yerleşik içerik ({@code builtIn=true}) seed
 * JSON'dan gelir ve silinemez; yüklenenler {@code type=UPLOAD}.
 */
public record ResourceDto(
		String id,
		boolean builtIn,
		String type,
		String title,
		String description,
		List<String> exams,
		int wordCount,
		int sentenceCount,
		int questionCount,
		Long passageId,
		Long quizSetId,
		String fileName,
		String createdAt,
		String notes,
		boolean deletable,
		String link) {
}
