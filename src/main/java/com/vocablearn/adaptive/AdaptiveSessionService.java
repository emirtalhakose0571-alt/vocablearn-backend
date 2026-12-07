package com.vocablearn.adaptive;

import com.vocablearn.adaptive.dto.AdaptiveSessionDto;
import com.vocablearn.adaptive.dto.AdaptiveSummaryDto;
import com.vocablearn.adaptive.dto.AnswerRequestDto;
import com.vocablearn.adaptive.dto.AnswerResultDto;

public interface AdaptiveSessionService {

	AdaptiveSessionDto create(Long userId, Integer size);

	AdaptiveSessionDto get(Long userId, String sessionId);

	AnswerResultDto answer(Long userId, String sessionId, AnswerRequestDto request);

	AdaptiveSummaryDto summary(Long userId);
}
