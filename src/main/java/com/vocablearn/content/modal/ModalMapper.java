package com.vocablearn.content.modal;

import org.springframework.stereotype.Component;

@Component
public class ModalMapper {

	public ModalCategorySummaryDto toSummary(ModalCategory category) {
		return new ModalCategorySummaryDto(
				category.getId(),
				category.getOrderIndex(),
				category.getTitle(),
				category.getUsageNote(),
				category.getEntries().size());
	}

	public ModalCategoryDetailDto toDetail(ModalCategory category) {
		return new ModalCategoryDetailDto(
				category.getId(),
				category.getOrderIndex(),
				category.getTitle(),
				category.getUsageNote(),
				category.getEntries().stream().map(this::toEntryDto).toList());
	}

	public ModalEntryDto toEntryDto(ModalEntry entry) {
		return new ModalEntryDto(
				entry.getId(),
				entry.getOrderIndex(),
				entry.getEnglishTerm(),
				entry.getTurkishMeaning(),
				entry.getExampleSentence());
	}
}
