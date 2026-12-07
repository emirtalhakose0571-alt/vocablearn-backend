package com.vocablearn.content.modal;

import java.util.List;

public record SeedModalCategory(
		int order,
		String title,
		String usageNote,
		List<SeedModalEntry> entries) {
}
