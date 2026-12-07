package com.vocablearn.adaptive;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Modal terms are patterns ("must have V3", "be able to", "would rather + V1
 * (than V1)"). The <em>head</em> is the literal run before the first
 * placeholder ("must have"); in an example sentence the head is blanked and
 * the verb stays visible ("She _____ studying ..." ← "must be").
 */
public final class ModalPattern {

	private static final Set<String> PLACEHOLDERS = Set.of("v1", "v2", "v3", "ving", "someone", "sb", "sth", "something");
	private static final Pattern PARENS = Pattern.compile("\\([^)]*\\)");

	private ModalPattern() {
	}

	static List<String> tokens(String term) {
		String t = BlankMaker.cleanTerm(term).replace("+", " ").toLowerCase(Locale.ROOT);
		t = PARENS.matcher(t).replaceAll(" ").trim();
		List<String> out = new ArrayList<>();
		for (String tok : t.split("\\s+")) {
			if (!tok.isBlank()) {
				out.add(tok);
			}
		}
		return out;
	}

	private static boolean isPlaceholder(String token) {
		return PLACEHOLDERS.contains(token.replaceAll("[^a-z0-9]", ""));
	}

	/** Literal tokens before the first placeholder; empty if the term starts with one. */
	public static String head(String term) {
		List<String> head = new ArrayList<>();
		for (String tok : tokens(term)) {
			if (isPlaceholder(tok)) {
				break;
			}
			head.add(tok);
		}
		return String.join(" ", head);
	}

	/** True when the head of {@code term} would also fill this blanked text (a second correct answer). */
	public static boolean fits(String term, String surface) {
		Pattern p = headPattern(head(term));
		return p != null && surface != null && p.matcher(surface.trim()).matches();
	}

	private static Pattern headPattern(String head) {
		if (head.isEmpty()) {
			return null;
		}
		StringBuilder regex = new StringBuilder("(?i)(?<![\\w-])");
		String[] toks = head.split(" ");
		for (int i = 0; i < toks.length; i++) {
			if (i > 0) {
				regex.append("\\s+");
			}
			regex.append(tokenRegex(toks[i]));
		}
		regex.append("(?![\\w-])");
		return Pattern.compile(regex.toString());
	}

	public static Optional<BlankMaker.Cloze> blank(String sentence, String term) {
		String head = head(term);
		Pattern p = headPattern(head);
		if (p == null || sentence == null) {
			return Optional.empty();
		}
		Matcher m = p.matcher(sentence);
		if (!m.find()) {
			return Optional.empty();
		}
		int start = m.start();
		int end = m.end();
		if (m.find()) {
			return Optional.empty(); // ambiguous
		}
		String text = sentence.substring(0, start) + BlankMaker.BLANK + sentence.substring(end);
		String surface = sentence.substring(start, end);
		return Optional.of(new BlankMaker.Cloze(text, surface, !TextNorm.norm(surface).equals(head), 1));
	}

	private static String tokenRegex(String token) {
		return switch (token) {
			case "be" -> "(?:am|is|are|was|were|be|been|being|'m|'s|'re)(?:\\s+not)?";
			case "get" -> "(?:get|gets|getting|got)";
			case "prefer" -> "prefers?";
			case "was/were", "were" , "was" -> "(?:was|were)";
			default -> Pattern.quote(token);
		};
	}
}
