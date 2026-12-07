package com.vocablearn.content.passage;

import java.util.List;

public interface PassageService {

	List<PassageSummaryDto> listPassages(String level);

	PassageDetailDto getPassageDetail(Long passageId);
}
