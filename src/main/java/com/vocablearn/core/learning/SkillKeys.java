package com.vocablearn.core.learning;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Builds the dotted "skill" keys every answer is tagged with
 * (e.g. {@code conj.cat.3}, {@code grammar.tense.past_perfect}). A key's
 * parents are found by cutting its last segment, so the topic tree needs no
 * table. Shared by producers (exercise) and consumers (analysis, adaptive).
 */
public final class SkillKeys {

	public static final String VOCAB = "vocab";
	public static final String CONJUNCTION = "conj";
	public static final String MODAL = "modal";
	public static final String GRAMMAR = "grammar";
	public static final String READING = "reading";
	public static final String EXAM = "exam";
	public static final String PASSIVE = "grammar.passive";

	private SkillKeys() {
	}

	public static String vocabPassage(Long passageId) {
		return "vocab.passage." + passageId;
	}

	public static String conjunctionCategory(Long categoryId) {
		return "conj.cat." + categoryId;
	}

	public static String modalCategory(Long categoryId) {
		return "modal.cat." + categoryId;
	}

	public static String reading(String questionTypeName) {
		return "reading." + questionTypeName.toLowerCase(Locale.ROOT);
	}

	public static String exam(String quizSetKind) {
		return "exam." + quizSetKind.toLowerCase(Locale.ROOT);
	}

	/** Parent of a key, or {@code null} for a root ({@code grammar.tense.past_perfect} -&gt; {@code grammar.tense}). */
	public static String parent(String key) {
		int dot = key.lastIndexOf('.');
		return dot < 0 ? null : key.substring(0, dot);
	}

	/** All ancestors, nearest first: {@code grammar.tense.past_perfect} -&gt; [grammar.tense, grammar]. */
	public static List<String> ancestors(String key) {
		List<String> result = new ArrayList<>();
		for (String p = parent(key); p != null; p = parent(p)) {
			result.add(p);
		}
		return result;
	}

	public static String root(String key) {
		int dot = key.indexOf('.');
		return dot < 0 ? key : key.substring(0, dot);
	}
}
