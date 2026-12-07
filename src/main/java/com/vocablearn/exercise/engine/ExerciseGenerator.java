package com.vocablearn.exercise.engine;

import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.core.learning.Learnable;
import com.vocablearn.exercise.dto.ExerciseDto;
import java.util.List;

/** Strategy interface: one implementation per {@link ExerciseType}, selected by {@link ExerciseGeneratorFactory}. */
public interface ExerciseGenerator {

	ExerciseType supports();

	ExerciseDto generate(List<Learnable> items);
}
