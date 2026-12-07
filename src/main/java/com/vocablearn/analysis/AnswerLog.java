package com.vocablearn.analysis;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Append-only record of every analysed answer, so scores can be rebuilt if the formula changes. */
@Entity
@Table(name = "answer_log")
@Getter
@Setter
@NoArgsConstructor
public class AnswerLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "answered_at", nullable = false)
	private Instant answeredAt;

	@Column(nullable = false, length = 40)
	private String source;

	@Column(name = "exercise_type", length = 30)
	private String exerciseType;

	@Column(name = "item_ref", nullable = false, length = 80)
	private String itemRef;

	@Column(name = "skill_keys", nullable = false, length = 255)
	private String skillKeys;

	@Column(name = "concept_key", length = 80)
	private String conceptKey;

	@Column(nullable = false)
	private boolean correct;

	@Column(name = "chosen_concept_key", length = 80)
	private String chosenConceptKey;

	@Column(name = "answer_text", length = 255)
	private String answerText;
}
