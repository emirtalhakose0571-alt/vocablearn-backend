package com.vocablearn.resources;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LearningResourceRepository extends JpaRepository<LearningResource, Long> {

	List<LearningResource> findAllByOrderByCreatedAtDesc();
}
