package com.vocablearn.adaptive;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Blanks a term inside a sentence: exact match first, then a small set of
 * regular English inflections (adopt → adopting, study → studies, stop →
 * stopped, intervene in → intervened in). Multi-part terms ("not only ...
 * but also") get one blank per part. Ambiguous sentences (a part occurs
 * twice) and alternates next to the blank ("in/by contrast") are rejected.
 */
public final class BlankMaker {

	public static final String BLANK = "_____";

	/** {@code surface} is the text that was replaced (parts joined by " ... "). */
	public record Cloze(String text, String surface, boolean inflected, int blanks) {
	}

	private static final Set<String> PARTICLES = Set.of("in", "on", "of", "for", "to", "with", "at", "by", "from", "up",
			"out", "off", "into", "over", "about", "down", "away", "upon", "against", "through");
	private static final Pattern PARENS = Pattern.compile("\\([^)]*\\)");
	private static final Pattern PART_SPLIT = Pattern.compile("\\s*(?:\\.\\.\\.|…)\\s*");

	private BlankMaker() {
	}

	/** Text before the first "/", without parenthesised remarks, spaces collapsed. */
	public static String cleanTerm(String term) {
		if (term == null) {
			return "";
		}
		String t = term;
		int slash = t.indexOf('/');
		if (slash >= 0) {
			t = t.substring(0, slash);
		}
		return PARENS.matcher(t).replaceAll(" ").replaceAll("\\s+", " ").trim();
	}

	public static List<String> parts(String term) {
		List<String> out = new ArrayList<>();
		for (String p : PART_SPLIT.split(cleanTerm(term))) {
			if (!p.isBlank()) {
				out.add(p.trim());
			}
		}
		return out;
	}

	public static Optional<Cloze> blank(String sentence, String term) {
		if (sentence == null || sentence.isBlank()) {
			return Optional.empty();
		}
		List<String> parts = parts(term);
		if (parts.isEmpty()) {
			return Optional.empty();
		}
		List<int[]> spans = new ArrayList<>();
		boolean inflected = false;
		int from = 0;
		for (String part : parts) {
			int[] span = null;
			Pattern exact = Pattern.compile("(?i)(?<![\\w-])" + Pattern.quote(part) + "(?![\\w-])");
			if (count(exact, sentence) == 1) {
				span = find(exact, sentence, from);
			} else if (count(exact, sentence) == 0) {
				Pattern infl = inflectedPattern(part);
				if (infl != null && count(infl, sentence) == 1) {
					span = find(infl, sentence, from);
					inflected = true;
				}
			}
			if (span == null) {
				return Optional.empty();
			}
			spans.add(span);
			from = span[1];
		}
		StringBuilder text = new StringBuilder();
		List<String> surfaces = new ArrayList<>();
		int last = 0;
		for (int[] span : spans) {
			if (nextToSlash(sentence, span)) {
				return Optional.empty();
			}
			text.append(sentence, last, span[0]).append(BLANK);
			surfaces.add(sentence.substring(span[0], span[1]));
			last = span[1];
		}
		text.append(sentence.substring(last));
		return Optional.of(new Cloze(text.toString(), String.join(" ... ", surfaces), inflected, spans.size()));
	}

	/** Regex for regular inflections of the inflectable token; null when there is nothing to inflect. */
	static Pattern inflectedPattern(String part) {
		String[] tokens = part.toLowerCase().split("\\s+");
		int idx = tokens.length > 1 && PARTICLES.contains(tokens[tokens.length - 1]) ? 0 : tokens.length - 1;
		String t = tokens[idx];
		if (t.length() < 3 || !t.matches("[a-z]+")) {
			return null;
		}
		List<String> alts = new ArrayList<>();
		alts.add(Pattern.quote(t) + "(?:s|es|d|ed|ing)?");
		if (t.endsWith("e")) {
			alts.add(Pattern.quote(t.substring(0, t.length() - 1)) + "(?:ing|ed)");
		}
		if (t.endsWith("y")) {
			alts.add(Pattern.quote(t.substring(0, t.length() - 1)) + "i(?:es|ed)");
		}
		alts.add(Pattern.quote(t + t.charAt(t.length() - 1)) + "(?:ed|ing)");
		StringBuilder regex = new StringBuilder("(?i)(?<![\\w-])");
		for (int i = 0; i < tokens.length; i++) {
			if (i > 0) {
				regex.append("\\s+");
			}
			regex.append(i == idx ? "(?:" + String.join("|", alts) + ")" : Pattern.quote(tokens[i]));
		}
		regex.append("(?![\\w-])");
		return Pattern.compile(regex.toString());
	}

	private static int count(Pattern p, String s) {
		Matcher m = p.matcher(s);
		int n = 0;
		while (m.find()) {
			n++;
		}
		return n;
	}

	private static int[] find(Pattern p, String s, int from) {
		Matcher m = p.matcher(s);
		return m.find(from) ? new int[] {m.start(), m.end()} : null;
	}

	private static boolean nextToSlash(String s, int[] span) {
		int before = span[0] - 1;
		while (before >= 0 && s.charAt(before) == ' ') {
			before--;
		}
		int after = span[1];
		while (after < s.length() && s.charAt(after) == ' ') {
			after++;
		}
		return (before >= 0 && s.charAt(before) == '/') || (after < s.length() && s.charAt(after) == '/');
	}
}
