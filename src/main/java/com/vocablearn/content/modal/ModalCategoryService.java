package com.vocablearn.content.modal;

import java.util.List;

public interface ModalCategoryService {

	List<ModalCategorySummaryDto> listCategories();

	ModalCategoryDetailDto getCategoryDetail(Long categoryId);
}
