package com.vocablearn.adaptive;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Text comparison helpers for options: normalisation, Turkish gloss splitting, edit distance. */
public final class TextNorm {

	private static final Pattern SPACES = Pattern.compile("\\s+");
	private static final Pattern EDGE_PUNCT = Pattern.compile("^[\\p{Punct}…\\s]+|[\\p{Punct}…\\s]+$");
	private static final Pattern PARENS = Pattern.compile("\\([^)]*\\)");

	private TextNorm() {
	}

	public static String norm(String s) {
		if (s == null) {
			return "";
		}
		String t = SPACES.matcher(s.toLowerCase(Locale.ROOT).replace("...", " ").replace('…', ' ')).replaceAll(" ").trim();
		return EDGE_PUNCT.matcher(t).replaceAll("");
	}

	/** Comma/semicolon/slash separated meanings, normalised, without parenthesised remarks. */
	public static Set<String> glosses(String meaning) {
		Set<String> out = new LinkedHashSet<>();
		if (meaning == null) {
			return out;
		}
		for (String piece : PARENS.matcher(meaning).replaceAll(" ").split("[,;/]")) {
			String g = norm(piece);
			if (!g.isEmpty()) {
				out.add(g);
			}
		}
		return out;
	}

	/** First gloss is a Turkish infinitive (-mek / -mak): a free part-of-speech signal. */
	public static boolean isVerbGloss(String meaning) {
		Set<String> g = glosses(meaning);
		if (g.isEmpty()) {
			return false;
		}
		String first = g.iterator().next();
		return first.endsWith("mek") || first.endsWith("mak");
	}

	public static boolean glossesOverlap(String a, String b) {
		Set<String> ga = glosses(a);
		for (String g : glosses(b)) {
			if (ga.contains(g)) {
				return true;
			}
		}
		return false;
	}

	/** Levenshtein distance, capped: returns {@code max + 1} as soon as it is certain to exceed {@code max}. */
	public static int editDistance(String a, String b, int max) {
		if (Math.abs(a.length() - b.length()) > max) {
			return max + 1;
		}
		int[] prev = new int[b.length() + 1];
		int[] cur = new int[b.length() + 1];
		for (int j = 0; j <= b.length(); j++) {
			prev[j] = j;
		}
		for (int i = 1; i <= a.length(); i++) {
			cur[0] = i;
			int rowMin = cur[0];
			for (int j = 1; j <= b.length(); j++) {
				int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
				cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
				rowMin = Math.min(rowMin, cur[j]);
			}
			if (rowMin > max) {
				return max + 1;
			}
			int[] t = prev;
			prev = cur;
			cur = t;
		}
		return prev[b.length()];
	}

	public static int commonPrefix(String a, String b) {
		int n = Math.min(a.length(), b.length());
		int i = 0;
		while (i < n && a.charAt(i) == b.charAt(i)) {
			i++;
		}
		return i;
	}
}
