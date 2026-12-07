package com.vocablearn.content.modal;

public record ModalCategorySummaryDto(
		Long id,
		int order,
		String title,
		String usageNote,
		int entryCount) {
}
