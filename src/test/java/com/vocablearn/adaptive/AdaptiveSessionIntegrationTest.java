package com.vocablearn.adaptive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vocablearn.exercise.session.ExerciseSessionRepository;
import com.vocablearn.exercise.session.ExerciseSessionService;
import com.vocablearn.exercise.session.IssuedItem;
import com.vocablearn.exercise.session.IssuedOption;
import com.vocablearn.exercise.session.IssuedPair;
import com.vocablearn.exercise.session.SessionPayload;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * End to end: a fresh user studies, misses one concept by picking a
 * distractor, and ten minutes later that concept comes back as a DUE review.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdaptiveSessionIntegrationTest {

	/** A clock the test can move forward. */
	static final class MutableClock extends Clock {
		private Instant now = Instant.parse("2026-12-07T09:00:00Z");

		void advance(Duration d) {
			now = now.plus(d);
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}
	}

	@TestConfiguration
	static class ClockOverride {
		@Bean
		@Primary
		MutableClock testClock() {
			return new MutableClock();
		}
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private ExerciseSessionRepository sessionRepository;

	@Autowired
	private ExerciseSessionService sessionService;

	@Autowired
	private MutableClock clock;

	@Autowired
	private com.vocablearn.content.passage.ComprehensionQuestionRepository comprehensionQuestionRepository;

	@Autowired
	private com.vocablearn.analysis.AnswerLogRepository answerLogRepository;

	private Cookie register(String email) throws Exception {
		Cookie auth = mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"" + email + "\",\"displayName\":\"Çalışan\",\"password\":\"password123\"}"))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("access_token");
		assertThat(auth).isNotNull();
		return auth;
	}

	private JsonNode json(String body) {
		return objectMapper.readTree(body);
	}

	private JsonNode createSession(Cookie auth, int size) throws Exception {
		return json(mockMvc.perform(post("/api/adaptive/sessions").cookie(auth).contentType(MediaType.APPLICATION_JSON)
						.content("{\"size\":" + size + "}"))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
	}

	private SessionPayload payload(String sessionId) {
		return sessionService.read(sessionRepository.findById(UUID.fromString(sessionId)).orElseThrow());
	}

	private static List<Map<String, Object>> correctAnswers(SessionPayload key) {
		List<Map<String, Object>> answers = new ArrayList<>();
		for (IssuedItem item : key.getItems()) {
			if ("MATCHING".equals(item.getType())) {
				List<Map<String, String>> pairs = new ArrayList<>();
				for (IssuedPair p : item.getPairs()) {
					pairs.add(Map.of("leftId", p.getLeftId(), "rightId", p.getRightId()));
				}
				answers.add(Map.of("itemId", item.getItemId(), "pairs", pairs));
			} else {
				answers.add(Map.of("itemId", item.getItemId(), "selectedOptionId", item.getCorrectOptionId()));
			}
		}
		return answers;
	}

	@Test
	void studyMissReviewLoop() throws Exception {
		Cookie auth = register("adaptive@example.com");

		// 1) Cold start: only new material and past-exam questions; nothing in the response gives the answer away.
		JsonNode session = createSession(auth, 10);
		String sessionId = session.get("sessionId").asString();
		assertThat(session.get("totalUnits").asInt()).isEqualTo(10);
		assertThat(session.get("plan").get("due").asInt()).isZero();
		assertThat(session.get("plan").get("weak").asInt()).isZero();
		for (JsonNode item : session.get("items")) {
			if (item.get("options").isArray()) {
				for (JsonNode o : item.get("options")) {
					assertThat(o.get("optionId").asString()).matches("o[1-5]|[A-E]");
				}
			}
			assertThat(item.has("correctOptionId")).isFalse();
		}

		// 2) Answer everything; miss exactly one concept item by picking a distractor that is itself a concept.
		SessionPayload key = payload(sessionId);
		IssuedItem missed = null;
		IssuedOption distractor = null;
		for (IssuedItem item : key.getItems()) {
			if (missed == null && item.getConceptKey() != null && !"MATCHING".equals(item.getType())) {
				for (IssuedOption o : item.getOptions()) {
					if (!o.getOptionId().equals(item.getCorrectOptionId()) && o.getConceptKey() != null) {
						missed = item;
						distractor = o;
						break;
					}
				}
			}
		}
		assertThat(missed).as("a concept item with concept distractors").isNotNull();

		List<Map<String, Object>> answers = new ArrayList<>();
		for (IssuedItem item : key.getItems()) {
			if ("MATCHING".equals(item.getType())) {
				List<Map<String, String>> pairs = new ArrayList<>();
				for (IssuedPair p : item.getPairs()) {
					pairs.add(Map.of("leftId", p.getLeftId(), "rightId", p.getRightId()));
				}
				answers.add(Map.of("itemId", item.getItemId(), "pairs", pairs));
			} else {
				String selected = item == missed ? distractor.getOptionId() : item.getCorrectOptionId();
				answers.add(Map.of("itemId", item.getItemId(), "selectedOptionId", selected));
			}
		}
		// The first answer goes alone (UI style), the rest in one batch.
		mockMvc.perform(post("/api/adaptive/sessions/" + sessionId + "/answers").cookie(auth)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("answers", List.of(answers.get(0))))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.completed").value(false));
		// Answering the same item again is refused.
		mockMvc.perform(post("/api/adaptive/sessions/" + sessionId + "/answers").cookie(auth)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("answers", List.of(answers.get(0))))))
				.andExpect(status().isBadRequest());
		JsonNode result = json(mockMvc.perform(post("/api/adaptive/sessions/" + sessionId + "/answers").cookie(auth)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("answers", answers.subList(1, answers.size())))))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
		assertThat(result.get("completed").asBoolean()).isTrue();
		assertThat(result.get("correctUnits").asInt()).isEqualTo(9);

		// Another user cannot see or answer this session.
		Cookie other = register("other@example.com");
		mockMvc.perform(get("/api/adaptive/sessions/" + sessionId).cookie(other)).andExpect(status().isNotFound());

		// 3) Aşama 2 analysis saw it: weak concept and the confusion pair.
		String weak = mockMvc.perform(get("/api/analysis/concepts/weak").cookie(auth))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(weak).contains(missed.getConceptKey());
		String confusions = mockMvc.perform(get("/api/analysis/confusions").cookie(auth))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(confusions).contains(missed.getConceptKey()).contains(distractor.getConceptKey());

		// 4) Eleven minutes later the missed concept is due and comes back as a review.
		clock.advance(Duration.ofMinutes(11));
		JsonNode next = createSession(auth, 10);
		assertThat(next.get("plan").get("due").asInt()).isGreaterThanOrEqualTo(1);
		SessionPayload nextKey = payload(next.get("sessionId").asString());
		Map<String, String> reasonByConcept = new HashMap<>();
		IssuedItem review = null;
		for (IssuedItem item : nextKey.getItems()) {
			if ("MATCHING".equals(item.getType())) {
				item.getPairs().forEach(p -> reasonByConcept.put(p.getConceptKey(), p.getReason()));
			} else if (item.getConceptKey() != null) {
				reasonByConcept.put(item.getConceptKey(), item.getReason());
				if (item.getConceptKey().equals(missed.getConceptKey())) {
					review = item;
				}
			}
		}
		assertThat(reasonByConcept.get(missed.getConceptKey())).isEqualTo("DUE");
		if (review != null && review.getOptions().stream().anyMatch(o -> o.getConceptKey() != null)) {
			// Requirement 3: the concept the user confused it with is among the options again.
			String confusedKey = distractor.getConceptKey();
			assertThat(review.getOptions()).anyMatch(o -> confusedKey.equals(o.getConceptKey()));
		}

		// Served reviews count toward the daily cap only once answered.
		mockMvc.perform(get("/api/adaptive/summary").cookie(auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.reviewedToday").value(0))
				.andExpect(jsonPath("$.dailyCap").value(40));
		String nextId = next.get("sessionId").asString();
		mockMvc.perform(post("/api/adaptive/sessions/" + nextId + "/answers").cookie(auth)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("answers", correctAnswers(nextKey)))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.completed").value(true));
		mockMvc.perform(get("/api/adaptive/summary").cookie(auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.reviewedToday").value(next.get("plan").get("due").asInt()));
		mockMvc.perform(get("/api/adaptive/summary")).andExpect(status().isUnauthorized());
	}

	@Test
	void weakReadingSkillsBringReadingQuestionsWithTheirPassage() throws Exception {
		Cookie auth = register("reader-adaptive@example.com");

		// Miss every comprehension question of the first six passages.
		for (long passageId = 1; passageId <= 6; passageId++) {
			List<Map<String, Object>> wrong = new ArrayList<>();
			for (var q : comprehensionQuestionRepository.findAll()) {
				if (q.getPassage().getId() == passageId) {
					wrong.add(Map.of("questionId", q.getId(), "selectedOptionIndex", q.getCorrectOptionIndex() == 0 ? 1 : 0));
				}
			}
			mockMvc.perform(post("/api/passages/" + passageId + "/questions/submit").cookie(auth)
							.contentType(MediaType.APPLICATION_JSON)
							.content(objectMapper.writeValueAsString(Map.of("answers", wrong))))
					.andExpect(status().isOk());
		}

		JsonNode session = createSession(auth, 15);
		String sessionId = session.get("sessionId").asString();
		List<JsonNode> reading = new ArrayList<>();
		for (JsonNode item : session.get("items")) {
			if ("READING".equals(item.get("type").asString())) {
				reading.add(item);
			}
		}
		assertThat(reading).as("weak reading skills are targeted").isNotEmpty();
		java.util.Set<String> passages = new java.util.HashSet<>();
		for (JsonNode item : reading) {
			assertThat(item.get("context").asString()).isNotBlank();
			assertThat(passages.add(item.get("contextTitle").asString())).as("one question per passage").isTrue();
			assertThat(item.has("correctOptionId")).isFalse();
		}

		// Answer one reading item correctly: it is logged like the passage page's questions.
		IssuedItem key = payload(sessionId).item(reading.get(0).get("itemId").asString());
		mockMvc.perform(post("/api/adaptive/sessions/" + sessionId + "/answers").cookie(auth)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("answers",
								List.of(Map.of("itemId", key.getItemId(), "selectedOptionId", key.getCorrectOptionId()))))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.feedback[0].correct").value(true));
		assertThat(answerLogRepository.findAll()).anyMatch(l -> "ADAPTIVE".equals(l.getSource())
				&& key.getExpectedRef().equals(l.getItemRef()) && l.isCorrect());
	}
}
