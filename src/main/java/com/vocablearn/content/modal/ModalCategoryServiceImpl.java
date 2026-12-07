package com.vocablearn.content.modal;

import com.vocablearn.core.exception.ResourceNotFoundException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ModalCategoryServiceImpl implements ModalCategoryService {

	private final ModalCategoryRepository categoryRepository;
	private final ModalMapper modalMapper;

	@Override
	public List<ModalCategorySummaryDto> listCategories() {
		return categoryRepository.findAllByOrderByOrderIndexAsc().stream()
				.map(modalMapper::toSummary)
				.toList();
	}

	@Override
	public ModalCategoryDetailDto getCategoryDetail(Long categoryId) {
		ModalCategory category = categoryRepository.findById(categoryId)
				.orElseThrow(() -> new ResourceNotFoundException("Modal category not found: " + categoryId));
		return modalMapper.toDetail(category);
	}
}
