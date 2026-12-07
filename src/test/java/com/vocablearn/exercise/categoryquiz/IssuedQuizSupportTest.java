package com.vocablearn.exercise.categoryquiz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.vocablearn.core.exception.BadRequestException;
import com.vocablearn.core.exception.ResourceNotFoundException;
import com.vocablearn.exercise.categoryquiz.IssuedQuizSupport.Graded;
import com.vocablearn.exercise.dto.ExerciseAnswerDto;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseItemDto;
import com.vocablearn.exercise.dto.ExerciseOptionDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import com.vocablearn.exercise.event.AnswerSource;
import com.vocablearn.exercise.session.ExerciseSession;
import com.vocablearn.exercise.session.ExerciseSessionRepository;
import com.vocablearn.exercise.session.ExerciseSessionService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class IssuedQuizSupportTest {

	@Mock
	private ExerciseSessionRepository repository;

	private final Map<UUID, ExerciseSession> table = new HashMap<>();
	private IssuedQuizSupport support;

	@BeforeEach
	void setUp() {
		when(repository.save(any())).thenAnswer(inv -> {
			ExerciseSession s = inv.getArgument(0);
			table.put(s.getId(), s);
			return s;
		});
		when(repository.findById(any())).thenAnswer(inv -> Optional.ofNullable(table.get(inv.<UUID>getArgument(0))));
		Clock clock = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC);
		support = new IssuedQuizSupport(new ExerciseSessionService(repository, JsonMapper.builder().build(), clock));
	}

	private ExerciseDto issueOne() {
		// Generator convention: item id = correct entry id (17); options are entry ids.
		ExerciseDto generated = ExerciseDto.ofItems("CATEGORY_QUIZ", List.of(new ExerciseItemDto("17", "Hangisi?",
				List.of(new ExerciseOptionDto("4", "because of"), new ExerciseOptionDto("17", "despite"),
						new ExerciseOptionDto("9", "so")))));
		return support.issue(7L, AnswerSource.CONJUNCTION_CATEGORY_QUIZ, generated);
	}

	private static ExerciseSubmissionDto answer(String sessionId, String itemId, String option) {
		return new ExerciseSubmissionDto(List.of(new ExerciseAnswerDto(itemId, option)), List.of(), List.of(), sessionId);
	}

	@Test
	void issue_hidesTheAnswerBehindOpaqueItemIds() {
		ExerciseDto issued = issueOne();
		assertThat(issued.sessionId()).isNotBlank();
		assertThat(issued.items()).extracting(ExerciseItemDto::itemId).containsExactly("q1");
	}

	@Test
	void grade_usesTheStoredKey() {
		ExerciseDto issued = issueOne();
		Graded graded = support.grade(7L, AnswerSource.CONJUNCTION_CATEGORY_QUIZ, answer(issued.sessionId(), "q1", "4"));

		assertThat(graded.result().correctCount()).isZero();
		assertThat(graded.result().itemResults().get(0).correctOptionId()).isEqualTo("17");
		assertThat(graded.items()).singleElement().satisfies(i -> {
			assertThat(i.expectedEntryId()).isEqualTo(17L);
			assertThat(i.selectedEntryId()).isEqualTo(4L);
		});
	}

	@Test
	void forgedItemIdsAreIgnored_andForeignOptionsRejected() {
		ExerciseDto issued = issueOne();
		Graded graded = support.grade(7L, AnswerSource.CONJUNCTION_CATEGORY_QUIZ, answer(issued.sessionId(), "17", "17"));
		assertThat(graded.items()).isEmpty();
		assertThat(graded.result().correctCount()).isZero();

		ExerciseDto again = issueOne();
		assertThatThrownBy(() -> support.grade(7L, AnswerSource.CONJUNCTION_CATEGORY_QUIZ,
				answer(again.sessionId(), "q1", "999"))).isInstanceOf(BadRequestException.class);
	}

	@Test
	void sessionRules_missing_secondSubmit_otherUser_otherPurpose() {
		assertThatThrownBy(() -> support.grade(7L, AnswerSource.CONJUNCTION_CATEGORY_QUIZ, answer(null, "q1", "17")))
				.isInstanceOf(BadRequestException.class);

		ExerciseDto issued = issueOne();
		assertThatThrownBy(() -> support.grade(8L, AnswerSource.CONJUNCTION_CATEGORY_QUIZ,
				answer(issued.sessionId(), "q1", "17"))).isInstanceOf(ResourceNotFoundException.class);
		assertThatThrownBy(() -> support.grade(7L, AnswerSource.MODAL_CATEGORY_QUIZ,
				answer(issued.sessionId(), "q1", "17"))).isInstanceOf(ResourceNotFoundException.class);

		support.grade(7L, AnswerSource.CONJUNCTION_CATEGORY_QUIZ, answer(issued.sessionId(), "q1", "17"));
		assertThatThrownBy(() -> support.grade(7L, AnswerSource.CONJUNCTION_CATEGORY_QUIZ,
				answer(issued.sessionId(), "q1", "17"))).isInstanceOf(BadRequestException.class);
	}
}
