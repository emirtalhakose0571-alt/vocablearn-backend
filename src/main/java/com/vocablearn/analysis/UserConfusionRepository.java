package com.vocablearn.analysis;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserConfusionRepository extends JpaRepository<UserConfusion, Long> {

	Optional<UserConfusion> findByUserIdAndExpectedKeyAndChosenKey(Long userId, String expectedKey, String chosenKey);

	List<UserConfusion> findByUserId(Long userId);

	List<UserConfusion> findByUserIdAndExpectedKeyOrUserIdAndChosenKey(
			Long userId1, String expectedKey, Long userId2, String chosenKey);
}
