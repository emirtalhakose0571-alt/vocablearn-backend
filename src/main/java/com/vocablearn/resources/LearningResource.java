package com.vocablearn.resources;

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

/** Kullanıcının yüklediği bir PDF kaynağı ve ondan üretilen içeriğe bağlantılar. */
@Entity
@Table(name = "learning_resources")
@Getter
@Setter
@NoArgsConstructor
public class LearningResource {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "owner_id")
	private Long ownerId;

	@Column(nullable = false)
	private String title;

	@Column(nullable = false, length = 20)
	private String exam;

	@Column(name = "file_name")
	private String fileName;

	@Column(name = "passage_id")
	private Long passageId;

	@Column(name = "quiz_set_id")
	private Long quizSetId;

	@Column(name = "word_count", nullable = false)
	private int wordCount;

	@Column(name = "sentence_count", nullable = false)
	private int sentenceCount;

	@Column(name = "question_count", nullable = false)
	private int questionCount;

	@Column(columnDefinition = "TEXT")
	private String notes;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;
}
