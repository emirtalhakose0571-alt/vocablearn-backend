package com.vocablearn.adaptive;

import com.vocablearn.exercise.session.IssuedItem;
import com.vocablearn.exercise.session.IssuedOption;
import com.vocablearn.exercise.session.IssuedPair;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Rejects any generated item that could be unanswerable, ambiguous or leak its answer (design §4.6). */
public final class TemplateValidator {

	private TemplateValidator() {
	}

	/** Problems found; empty means valid. {@code answerSurface} is the hidden text of a cloze (may be null). */
	public static List<String> validate(IssuedItem item, String answerSurface) {
		List<String> problems = new ArrayList<>();
		String type = item.getType();
		if ("MATCHING".equals(type)) {
			validateMatching(item, problems);
			return problems;
		}
		if (item.getPrompt() == null || item.getPrompt().isBlank() || item.getPrompt().length() > 600) {
			problems.add("prompt blank or too long");
		}
		List<IssuedOption> options = item.getOptions();
		if (options == null || options.size() != AdaptiveParams.OPTION_COUNT) {
			problems.add("need exactly " + AdaptiveParams.OPTION_COUNT + " options");
			return problems;
		}
		Set<String> ids = new HashSet<>();
		Set<String> texts = new HashSet<>();
		int correct = 0;
		IssuedOption answer = null;
		for (IssuedOption o : options) {
			if (!ids.add(o.getOptionId())) {
				problems.add("duplicate option id");
			}
			if (o.getText() == null || o.getText().isBlank()) {
				problems.add("blank option");
			} else if (!texts.add(TextNorm.norm(o.getText()))) {
				problems.add("duplicate option text: " + o.getText());
			}
			if (o.getOptionId().equals(item.getCorrectOptionId())) {
				correct++;
				answer = o;
			}
		}
		if (correct != 1) {
			problems.add("exactly one option must be correct");
		}
		if ("EXAM".equals(type)) {
			return problems;
		}
		if (answer != null) {
			for (IssuedOption o : options) {
				if (o != answer && o.getMeaning() != null && answer.getMeaning() != null
						&& TextNorm.glossesOverlap(o.getMeaning(), answer.getMeaning())) {
					problems.add("distractor shares a meaning with the answer: " + o.getText());
				}
			}
		}
		if ("FILL_BLANK".equals(type)) {
			String prompt = item.getPrompt() == null ? "" : item.getPrompt();
			if (!prompt.contains(BlankMaker.BLANK)) {
				problems.add("cloze without blank");
			}
			if (answerSurface != null) {
				for (String piece : answerSurface.split(" \\.\\.\\. ")) {
					if (containsWord(prompt, piece)) {
						problems.add("cloze leaks the answer");
					}
				}
			}
			if (answer != null && containsWord(prompt, answer.getText())) {
				problems.add("cloze contains the answer option");
			}
		}
		return problems;
	}

	private static boolean containsWord(String text, String word) {
		if (word == null || word.isBlank()) {
			return false;
		}
		return Pattern.compile("(?i)(?<![\\w-])" + Pattern.quote(word.trim()) + "(?![\\w-])").matcher(text).find();
	}

	private static void validateMatching(IssuedItem item, List<String> problems) {
		List<IssuedPair> pairs = item.getPairs();
		if (pairs == null || pairs.size() < 4 || pairs.size() > 5) {
			problems.add("matching needs 4-5 pairs");
			return;
		}
		Set<String> lefts = new HashSet<>();
		Set<String> rights = new HashSet<>();
		List<String> rightTexts = new ArrayList<>();
		for (IssuedPair p : pairs) {
			if (!lefts.add(TextNorm.norm(p.getLeftText())) || p.getLeftText().isBlank()) {
				problems.add("duplicate or blank left text");
			}
			if (!rights.add(TextNorm.norm(p.getRightText())) || p.getRightText().isBlank()) {
				problems.add("duplicate or blank right text");
			}
			rightTexts.add(p.getRightText());
		}
		if (Template.MATCH_TERM_MEANING.name().equals(item.getTemplate())) {
			for (int i = 0; i < rightTexts.size(); i++) {
				for (int j = i + 1; j < rightTexts.size(); j++) {
					if (TextNorm.glossesOverlap(rightTexts.get(i), rightTexts.get(j))) {
						problems.add("matching meanings overlap");
					}
				}
			}
		}
	}
}
