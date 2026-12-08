package com.vocablearn.resources;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ResourceApiIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	private Cookie owner;
	private Cookie other;

	@BeforeEach
	void register() throws Exception {
		owner = register("res-owner");
		other = register("res-other");
	}

	@Test
	void builtInContentIsListedAndNotDeletable() throws Exception {
		mockMvc.perform(get("/api/resources").cookie(owner))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.id == 'builtin-passages')].builtIn").value(hasItem(true)))
				.andExpect(jsonPath("$[?(@.type == 'QUIZ_SET')].exams[*]").value(hasItem("YDS")))
				.andExpect(jsonPath("$[?(@.builtIn == true)].deletable").value(not(hasItem(true))));
	}

	@Test
	void uploadedPdfBecomesPassageAndQuizThenCanBeDeletedByOwnerOnly() throws Exception {
		byte[] pdf = pdf(List.of(
				"abandon - terk etmek",
				"resilient - dayanikli",
				"mitigate - hafifletmek",
				"",
				"Many residents abandon their lawns to grow food in the city.",
				"",
				"1. The committee ---- the proposal last week.",
				"A) rejected B) rejects C) will reject D) rejecting E) reject",
				"2. Scientists ---- that the climate is changing.",
				"A) claim B) claiming C) to claim D) claimed to E) being claimed",
				"",
				"Cevap anahtari",
				"1-A 2-A"));
		String body = mockMvc.perform(multipart("/api/resources")
				.file(new MockMultipartFile("file", "deneme_1.pdf", "application/pdf", pdf))
				.param("exam", "YDS").cookie(owner))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.title").value("deneme 1"))
				.andExpect(jsonPath("$.exams[0]").value("YDS"))
				.andExpect(jsonPath("$.wordCount").value(3))
				.andExpect(jsonPath("$.questionCount").value(2))
				.andExpect(jsonPath("$.deletable").value(true))
				.andReturn().getResponse().getContentAsString();
		String id = JsonPath.read(body, "$.id");
		Integer passageId = JsonPath.read(body, "$.passageId");
		Integer quizSetId = JsonPath.read(body, "$.quizSetId");
		long numericId = Long.parseLong(id.substring("upload-".length()));

		try {
			mockMvc.perform(get("/api/passages/" + passageId).cookie(owner))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.vocabulary.length()").value(3));
			mockMvc.perform(get("/api/quizzes/" + quizSetId).cookie(owner))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.questions[0].correctOption").value("A"))
					.andExpect(jsonPath("$.questions[0].examLabel").value("YDS"));
			mockMvc.perform(get("/api/resources").cookie(other))
					.andExpect(jsonPath("$[?(@.id == '" + id + "')].deletable").value(hasItem(false)));
			mockMvc.perform(delete("/api/resources/" + numericId).cookie(other)).andExpect(status().isForbidden());
		} finally {
			mockMvc.perform(delete("/api/resources/" + numericId).cookie(owner)).andExpect(status().isNoContent());
		}
		mockMvc.perform(get("/api/passages/" + passageId).cookie(owner)).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/quizzes/" + quizSetId).cookie(owner)).andExpect(status().isNotFound());
	}

	@Test
	void rejectsNonPdfAndPdfWithoutText() throws Exception {
		mockMvc.perform(multipart("/api/resources")
				.file(new MockMultipartFile("file", "x.pdf", "application/pdf", "hello".getBytes()))
				.cookie(owner))
				.andExpect(status().isBadRequest());
		mockMvc.perform(multipart("/api/resources")
				.file(new MockMultipartFile("file", "scan.pdf", "application/pdf", pdf(List.of())))
				.cookie(owner))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Taranmış")));
	}

	private Cookie register(String prefix) throws Exception {
		String body = """
				{"email":"%s-%d@example.com","displayName":"Reader","password":"password123"}
				""".formatted(prefix, System.nanoTime());
		return mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("access_token");
	}

	private static byte[] pdf(List<String> lines) throws Exception {
		try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			PDPage page = new PDPage();
			doc.addPage(page);
			try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
				cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
				float y = 740;
				for (String line : lines) {
					if (!line.isEmpty()) {
						cs.beginText();
						cs.newLineAtOffset(50, y);
						cs.showText(line);
						cs.endText();
					}
					y -= line.isEmpty() ? 30 : 14;
				}
			}
			doc.save(out);
			return out.toByteArray();
		}
	}
}
