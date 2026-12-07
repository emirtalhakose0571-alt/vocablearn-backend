package com.vocablearn.analysis;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserSkillStateRepository extends JpaRepository<UserSkillState, Long> {

	Optional<UserSkillState> findByUserIdAndSkillKey(Long userId, String skillKey);

	List<UserSkillState> findByUserId(Long userId);

	List<UserSkillState> findByUserIdAndSkillKeyIn(Long userId, Collection<String> skillKeys);
}
