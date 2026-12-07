package com.vocablearn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ErrorAnalysisIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	private JsonNode json(String body) {
		return objectMapper.readTree(body);
	}

	@Test
	void wrongAnswersShowUpAsWeaknessesAndConfusions() throws Exception {
		Cookie auth = mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"analysis@example.com\",\"displayName\":\"Analiz\",\"password\":\"password123\"}"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getCookie("access_token");
		assertThat(auth).isNotNull();

		// 1) Conjunction category quiz: answer the first question with a wrong option.
		JsonNode quiz = json(mockMvc.perform(get("/api/conjunctions/category-quiz?count=3").cookie(auth))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
		JsonNode first = quiz.get("items").get(0);
		String itemId = first.get("itemId").asString();
		String wrongOption = null;
		for (JsonNode option : first.get("options")) {
			if (!option.get("optionId").asString().equals(itemId)) {
				wrongOption = option.get("optionId").asString();
				break;
			}
		}
		assertThat(wrongOption).isNotNull();
		String submission = objectMapper.writeValueAsString(Map.of(
				"answers", List.of(Map.of("itemId", itemId, "selectedOptionId", wrongOption)),
				"matchAnswers", List.of(), "typingAnswers", List.of()));
		mockMvc.perform(post("/api/conjunctions/category-quiz/submit").cookie(auth)
						.contentType(MediaType.APPLICATION_JSON).content(submission))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.correctCount").value(0));

		// 2) Past-exam grammar set: answer the first question wrong.
		JsonNode sets = json(mockMvc.perform(get("/api/quizzes").cookie(auth))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
		long grammarSetId = sets.get(0).get("id").asLong();
		JsonNode set = json(mockMvc.perform(get("/api/quizzes/" + grammarSetId).cookie(auth))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
		JsonNode question = set.get("questions").get(0);
		String correct = question.get("correctOption").asString();
		String wrong = "A".equals(correct) ? "B" : "A";
		mockMvc.perform(post("/api/quizzes/" + grammarSetId + "/answers").cookie(auth)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"answers\":[{\"questionId\":" + question.get("id").asLong()
								+ ",\"selectedOption\":\"" + wrong + "\"}]}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.results[0].correct").value(false))
				.andExpect(jsonPath("$.results[0].correctOption").value(correct))
				.andExpect(jsonPath("$.results[0].skillKeys[0]").exists());

		// 3) The analysis endpoints reflect both answers.
		JsonNode tree = json(mockMvc.perform(get("/api/analysis/skills").cookie(auth))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
		List<String> roots = tree.valueStream().map(n -> n.get("skillKey").asString()).toList();
		assertThat(roots).contains("conj", "grammar");

		mockMvc.perform(get("/api/analysis/confusions?kind=conj").cookie(auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].kind").value("conj"))
				.andExpect(jsonPath("$[0].a.term").exists());

		mockMvc.perform(get("/api/analysis/weaknesses?minAttempts=1").cookie(auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].status").exists());

		mockMvc.perform(get("/api/analysis/concepts/weak").cookie(auth)).andExpect(status().isOk());
		mockMvc.perform(get("/api/progress/me").cookie(auth)).andExpect(status().isOk());
		mockMvc.perform(get("/api/analysis/skills")).andExpect(status().isUnauthorized());
	}
}
