package com.vocablearn.core.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

	/** Injected wherever "now" matters, so tests can pin or advance time. */
	@Bean
	public Clock clock() {
		return Clock.systemUTC();
	}
}
