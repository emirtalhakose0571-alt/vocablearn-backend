package com.vocablearn.content.passage;

import java.util.List;

public record ParagraphDto(int order, List<SentenceDto> sentences) {
}
