package com.vocablearn.analysis;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A user's weakness on one skill node (leaf or parent), e.g. {@code conj.cat.3} or {@code grammar.tense}. */
@Entity
@Table(name = "user_skill_state", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "skill_key"}))
@Getter
@Setter
@NoArgsConstructor
public class UserSkillState extends ScoredState {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "skill_key", nullable = false, length = 80)
	private String skillKey;
}
