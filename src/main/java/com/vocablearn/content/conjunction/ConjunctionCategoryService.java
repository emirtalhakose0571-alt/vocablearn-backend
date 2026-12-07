package com.vocablearn.content.conjunction;

import java.util.List;

public interface ConjunctionCategoryService {

	List<ConjunctionCategorySummaryDto> listCategories();

	ConjunctionCategoryDetailDto getCategoryDetail(Long categoryId);

	/** Every entry across every category, in category/entry order, for the "browse all in sequence" card view. */
	List<ConjunctionEntryWithCategoryDto> listAllEntries();
}
