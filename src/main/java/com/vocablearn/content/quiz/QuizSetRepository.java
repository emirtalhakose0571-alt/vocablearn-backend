package com.vocablearn.content.quiz;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuizSetRepository extends JpaRepository<QuizSet, Long> {

	List<QuizSet> findAllByOrderByOrderIndexAsc();
}
