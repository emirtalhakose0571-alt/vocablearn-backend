package com.vocablearn.core.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProfileApiIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void profileCanBeReadUpdatedPasswordChangedAndDeleted() throws Exception {
		long n = System.nanoTime();
		String email = "profile-" + n + "@example.com";
		Cookie cookie = mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"displayName\":\"Eski Ad\",\"password\":\"password123\"}".formatted(email)))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("access_token");

		mockMvc.perform(get("/api/profile").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.email").value(email))
				.andExpect(jsonPath("$.passwordHash").doesNotExist());

		// Name only: no password needed.
		mockMvc.perform(put("/api/profile").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
				.content("{\"displayName\":\"Yeni Ad\",\"email\":\"%s\"}".formatted(email)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("Yeni Ad"));

		// Email change without the password is refused.
		String newEmail = "profile2-" + n + "@example.com";
		mockMvc.perform(put("/api/profile").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
				.content("{\"displayName\":\"Yeni Ad\",\"email\":\"%s\"}".formatted(newEmail)))
				.andExpect(status().isBadRequest());
		Cookie renewed = mockMvc.perform(put("/api/profile").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
				.content("{\"displayName\":\"Yeni Ad\",\"email\":\"%s\",\"currentPassword\":\"password123\"}"
						.formatted(newEmail)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.email").value(newEmail))
				.andReturn().getResponse().getCookie("access_token");

		mockMvc.perform(get("/api/auth/me").cookie(renewed)).andExpect(jsonPath("$.email").value(newEmail));

		mockMvc.perform(post("/api/profile/password").cookie(renewed).contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"wrong-pass\",\"newPassword\":\"newpassword1\"}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/profile/password").cookie(renewed).contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"password123\",\"newPassword\":\"newpassword1\"}"))
				.andExpect(status().isNoContent());
		mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"password\":\"newpassword1\"}".formatted(newEmail)))
				.andExpect(status().isOk());

		mockMvc.perform(delete("/api/profile").cookie(renewed).contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"newpassword1\"}"))
				.andExpect(status().isNoContent());
		mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"password\":\"newpassword1\"}".formatted(newEmail)))
				.andExpect(status().isUnauthorized());
	}
}
