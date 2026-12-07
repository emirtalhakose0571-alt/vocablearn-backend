package com.vocablearn.content.quiz;

import com.vocablearn.core.learning.SkillKeys;
import java.util.List;

/** Decides which skill keys a past-exam question tests, from its set kind and (for grammar) its correct option. */
public final class QuizSkillTagger {

	private QuizSkillTagger() {
	}

	/** Comma-separated skill keys, or {@code null} when the set kind is unknown. */
	public static String skillKeysFor(String setKind, QuizQuestion question) {
		List<String> keys = skillKeyList(setKind, question);
		return keys.isEmpty() ? null : String.join(",", keys);
	}

	public static List<String> skillKeyList(String setKind, QuizQuestion question) {
		if (setKind == null) {
			return List.of();
		}
		if (QuizSetKind.GRAMMAR.name().equals(setKind)) {
			String correctText = optionText(question, question.getCorrectOption());
			List<String> keys = correctText == null ? List.of() : GrammarFormClassifier.skillKeysOf(correctText);
			return keys.isEmpty() ? List.of(SkillKeys.GRAMMAR) : keys;
		}
		return List.of(SkillKeys.exam(setKind));
	}

	/** Text of option A–E, or {@code null} for anything else. */
	public static String optionText(QuizQuestion question, String letter) {
		if (letter == null) {
			return null;
		}
		return switch (letter.trim().toUpperCase()) {
			case "A" -> question.getOptionA();
			case "B" -> question.getOptionB();
			case "C" -> question.getOptionC();
			case "D" -> question.getOptionD();
			case "E" -> question.getOptionE();
			default -> null;
		};
	}

	/** Parses a stored comma-separated list back into keys. */
	public static List<String> parse(String skillKeys) {
		if (skillKeys == null || skillKeys.isBlank()) {
			return List.of();
		}
		return List.of(skillKeys.split(","));
	}
}
