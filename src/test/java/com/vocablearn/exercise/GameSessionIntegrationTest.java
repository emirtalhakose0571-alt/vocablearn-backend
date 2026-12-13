package com.vocablearn.exercise;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vocablearn.analysis.AnswerLog;
import com.vocablearn.analysis.AnswerLogRepository;
import com.vocablearn.content.passage.VocabularyWord;
import com.vocablearn.content.passage.VocabularyWordRepository;
import com.vocablearn.core.auth.AppUserRepository;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Passage / conjunction games on server-issued sessions: the payload must not
 * give the answer away, grading uses the server's key, and only the first
 * answer to an item reaches the error analysis.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GameSessionIntegrationTest {

	private static final long PASSAGE = 1L;

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private ObjectMapper objectMapper;
	@Autowired
	private VocabularyWordRepository wordRepository;
	@Autowired
	private AnswerLogRepository answerLogRepository;
	@Autowired
	private AppUserRepository userRepository;

	private Cookie auth;
	private Long userId;

	@BeforeEach
	void register() throws Exception {
		String email = "games-" + System.nanoTime() + "@example.com";
		auth = mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"" + email + "\",\"displayName\":\"Oyuncu\",\"password\":\"password123\"}"))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("access_token");
		userId = userRepository.findByEmail(email).orElseThrow().getId();
	}

	private JsonNode getJson(String url) throws Exception {
		return objectMapper.readTree(mockMvc.perform(get(url).cookie(auth)).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString());
	}

	private JsonNode submit(String url, String body, int expectedStatus) throws Exception {
		String response = mockMvc.perform(post(url).cookie(auth).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().is(expectedStatus)).andReturn().getResponse().getContentAsString();
		return objectMapper.readTree(response);
	}

	private Map<String, String> meaningByTerm() {
		Map<String, String> m = new HashMap<>();
		for (VocabularyWord w : wordRepository.findByPassageIdOrderByOrderIndexAsc(PASSAGE)) {
			m.put(w.getEnglishTerm(), w.getTurkishMeaning());
		}
		return m;
	}

	private List<AnswerLog> myLogs() {
		return answerLogRepository.findAll().stream().filter(l -> userId.equals(l.getUserId())).toList();
	}

	@Test
	void multipleChoice_payloadHidesKey_andGradesOnServer() throws Exception {
		JsonNode ex = getJson("/api/passages/1/exercises/MULTIPLE_CHOICE");
		String sessionId = ex.get("sessionId").asString();
		assertThat(sessionId).isNotBlank();
		Map<String, String> meanings = meaningByTerm();

		List<String> answers = new ArrayList<>();
		int expectedCorrect = 0;
		int i = 0;
		for (JsonNode item : ex.get("items")) {
			String itemId = item.get("itemId").asString();
			assertThat(itemId).startsWith("q");
			String correctText = meanings.get(item.get("prompt").asString());
			String pick = null;
			for (JsonNode o : item.get("options")) {
				assertThat(o.get("optionId").asString()).startsWith("o").isNotEqualTo(itemId);
				boolean isCorrect = o.get("text").asString().equals(correctText);
				// answer the even items correctly, the odd ones wrong
				if ((i % 2 == 0) == isCorrect && pick == null) {
					pick = o.get("optionId").asString();
				}
			}
			if (i % 2 == 0) {
				expectedCorrect++;
			}
			answers.add("{\"itemId\":\"" + itemId + "\",\"selectedOptionId\":\"" + pick + "\"}");
			i++;
		}
		String body = "{\"sessionId\":\"" + sessionId + "\",\"answers\":[" + String.join(",", answers) + "]}";
		JsonNode result = submit("/api/passages/1/exercises/MULTIPLE_CHOICE/submit", body, 200);
		assertThat(result.get("correctCount").asInt()).isEqualTo(expectedCorrect);
		assertThat(result.get("totalCount").asInt()).isEqualTo(i);
		assertThat(myLogs()).hasSize(i);

		// answering again (retry) still grades, but does not reach the analysis twice
		JsonNode again = submit("/api/passages/1/exercises/MULTIPLE_CHOICE/submit", body, 200);
		assertThat(again.get("correctCount").asInt()).isEqualTo(expectedCorrect);
		assertThat(myLogs()).hasSize(i);
	}

	@Test
	void forgedOrForeignAnswersAreRejected() throws Exception {
		JsonNode ex = getJson("/api/passages/1/exercises/MULTIPLE_CHOICE");
		String sessionId = ex.get("sessionId").asString();
		String itemId = ex.get("items").get(0).get("itemId").asString();

		submit("/api/passages/1/exercises/MULTIPLE_CHOICE/submit",
				"{\"sessionId\":\"" + sessionId + "\",\"answers\":[{\"itemId\":\"999\",\"selectedOptionId\":\"999\"}]}", 400);
		submit("/api/passages/1/exercises/MULTIPLE_CHOICE/submit",
				"{\"sessionId\":\"" + sessionId + "\",\"answers\":[{\"itemId\":\"" + itemId + "\",\"selectedOptionId\":\"o99\"}]}", 400);
		// same session on another passage / another game type
		submit("/api/passages/2/exercises/MULTIPLE_CHOICE/submit",
				"{\"sessionId\":\"" + sessionId + "\",\"answers\":[]}", 400);
		submit("/api/passages/1/exercises/MATCHING/submit",
				"{\"sessionId\":\"" + sessionId + "\",\"matchAnswers\":[]}", 404);
		// no session at all
		submit("/api/passages/1/exercises/MULTIPLE_CHOICE/submit", "{}", 400);
		assertThat(myLogs()).isEmpty();
	}

	@Test
	void matching_roundsAreSelfContained_andGradedByServerKey() throws Exception {
		JsonNode ex = getJson("/api/passages/1/exercises/MATCHING");
		String sessionId = ex.get("sessionId").asString();
		JsonNode left = ex.get("matchLeftItems");
		JsonNode right = ex.get("matchRightItems");
		assertThat(left.size()).isEqualTo(right.size()).isGreaterThan(0);
		Map<String, String> meanings = meaningByTerm();

		// first round only: lefts 0..5 pair with rights 0..5
		int round = Math.min(6, left.size());
		Map<String, String> rightIdByText = new HashMap<>();
		for (int i = 0; i < round; i++) {
			rightIdByText.put(right.get(i).get("text").asString(), right.get(i).get("id").asString());
		}
		List<String> pairs = new ArrayList<>();
		for (int i = 0; i < round; i++) {
			String leftId = left.get(i).get("id").asString();
			String rightId = rightIdByText.get(meanings.get(left.get(i).get("text").asString()));
			assertThat(rightId).as("round 1 right side holds the meaning of every round-1 left item").isNotNull();
			assertThat(rightId).isNotEqualTo(leftId);
			pairs.add("{\"leftId\":\"" + leftId + "\",\"rightId\":\"" + rightId + "\"}");
		}
		JsonNode result = submit("/api/passages/1/exercises/MATCHING/submit",
				"{\"sessionId\":\"" + sessionId + "\",\"matchAnswers\":[" + String.join(",", pairs) + "]}", 200);
		assertThat(result.get("correctCount").asInt()).isEqualTo(round);
		assertThat(myLogs()).hasSize(round).allMatch(AnswerLog::isCorrect);
	}

	@Test
	void typing_retriesGiveFeedbackButOnlyTheFirstAttemptCounts() throws Exception {
		JsonNode ex = getJson("/api/passages/1/exercises/TYPING");
		String sessionId = ex.get("sessionId").asString();
		String itemId = ex.get("items").get(0).get("itemId").asString();
		String url = "/api/passages/1/exercises/TYPING/submit";

		JsonNode wrong = submit(url, "{\"sessionId\":\"" + sessionId + "\",\"typingAnswers\":[{\"itemId\":\"" + itemId
				+ "\",\"typedText\":\"zzz\"}]}", 200);
		assertThat(wrong.get("itemResults").get(0).get("correct").asBoolean()).isFalse();
		String spelling = wrong.get("itemResults").get(0).get("correctOptionId").asString();
		assertThat(spelling).isNotBlank();

		JsonNode right = submit(url, "{\"sessionId\":\"" + sessionId + "\",\"typingAnswers\":[{\"itemId\":\"" + itemId
				+ "\",\"typedText\":\"" + spelling.toUpperCase() + "\"}]}", 200);
		assertThat(right.get("itemResults").get(0).get("correct").asBoolean()).isTrue();

		assertThat(myLogs()).hasSize(1).allMatch(l -> !l.isCorrect());
	}

	@Test
	void conjunctionGames_useSessionsToo() throws Exception {
		JsonNode ex = getJson("/api/conjunctions/1/exercises/MULTIPLE_CHOICE");
		assertThat(ex.get("sessionId").asString()).isNotBlank();
		assertThat(ex.get("items").get(0).get("itemId").asString()).startsWith("q");
	}

	@Test
	void badInputIsA400Not401() throws Exception {
		mockMvc.perform(get("/api/passages/1/exercises/NOT_A_TYPE").cookie(auth)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").exists());
		mockMvc.perform(post("/api/passages/1/questions/submit").cookie(auth).contentType(MediaType.APPLICATION_JSON)
				.content("{broken")).andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/passages/1/questions/submit").cookie(auth).contentType(MediaType.APPLICATION_JSON)
				.content("{}")).andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/passages/1/questions/submit").cookie(auth).contentType(MediaType.APPLICATION_JSON)
				.content("{\"answers\":[{\"questionId\":null,\"selectedOptionIndex\":0}]}")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/passages/99999/exercises/MULTIPLE_CHOICE").cookie(auth)).andExpect(status().isNotFound());
	}
}
