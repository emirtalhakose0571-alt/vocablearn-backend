package com.vocablearn.content.quiz;

import com.vocablearn.core.learning.SkillKeys;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Rule-based tagger for the grammar past-exam set (tense / modal / passive /
 * gerund-infinitive). Each option is a short verb phrase per blank
 * ("must have been / to be referring"); this decides which structural form
 * each phrase is, purely from its surface shape.
 *
 * <p>Server-side port of {@code splitBlanks}, {@code matchModal} and
 * {@code classifyForm} from the frontend's {@code grammarPatternHint.ts},
 * returning stable codes instead of Turkish labels, with these fixes:
 * negations ("not", "n't") and inner adverbs are ignored, common irregular
 * past forms ("came") are simple past, {@code will ...} is a future tense
 * rather than a modal, and "be" / "been" with nothing or an adjective-like
 * tail ("must be", "had been", "able to") is not counted as passive.
 * No external AI involved.
 */
public final class GrammarFormClassifier {

	/** One blank's form. {@code modalWord} is set only for modal forms (must, may, ...). */
	public record FormTag(String code, String baseSkill, boolean passive, String modalWord) {
	}

	/** Checked in order (longest first where one is a prefix of another); negations are already folded away. */
	private static final List<String> MODALS = List.of(
			"can", "could", "may", "might", "must", "shall", "should", "would", "ought to", "used to",
			"had better", "do have to", "does have to", "did have to", "have to", "has to", "had to",
			"need to", "need");

	private static final Set<String> FUTURE_AUX = Set.of("will");

	/** Negated auxiliaries folded to their bare form before matching ("won't" -&gt; "will", "didn't" -&gt; "did"). */
	private static final Map<String, String> NEGATED_AUX = Map.ofEntries(
			Map.entry("cannot", "can"), Map.entry("can't", "can"), Map.entry("won't", "will"),
			Map.entry("shan't", "shall"), Map.entry("mustn't", "must"), Map.entry("needn't", "need"),
			Map.entry("couldn't", "could"), Map.entry("shouldn't", "should"), Map.entry("wouldn't", "would"),
			Map.entry("mightn't", "might"), Map.entry("don't", "do"), Map.entry("doesn't", "does"),
			Map.entry("didn't", "did"), Map.entry("isn't", "is"), Map.entry("aren't", "are"),
			Map.entry("wasn't", "was"), Map.entry("weren't", "were"), Map.entry("hasn't", "has"),
			Map.entry("haven't", "have"), Map.entry("hadn't", "had"));

	/** Words ending in -ed / -ing that are not past forms / gerunds. */
	private static final Set<String> NOT_PAST_ED = Set.of(
			"need", "feed", "succeed", "proceed", "exceed", "bleed", "breed", "speed", "seed", "heed", "shed", "embed");
	private static final Set<String> NOT_GERUND_ING = Set.of(
			"sing", "bring", "ring", "swing", "sting", "cling", "fling", "spring", "string", "wring", "sling");

	private static final Set<String> INVARIANT_V1_V2_VERBS = Set.of(
			"cut", "put", "hit", "hurt", "cost", "cast", "shut", "split", "spread", "set", "bet", "let", "quit",
			"broadcast", "read", "burst", "bid", "rid");

	private static final Set<String> IRREGULAR_V2 = Set.of(
			"came", "went", "became", "began", "found", "made", "took", "gave", "saw", "led", "rose", "fell", "grew",
			"held", "brought", "thought", "built", "kept", "left", "lost", "meant", "met", "paid", "said", "sent",
			"spent", "stood", "told", "understood", "won", "wrote", "knew", "drew", "chose", "broke", "spoke", "arose",
			"sought", "taught", "caught", "bought", "fought", "felt", "heard", "got", "forgot", "ran", "sat", "slept",
			"struck", "threw", "wore", "withdrew", "overcame", "undertook", "underwent", "drove", "ate", "flew",
			"forbade", "froze", "hid", "lay", "rode", "rang", "sang", "sank", "shook", "shone", "stole", "swam",
			"swore", "tore", "woke", "bore", "beat", "bent", "bled", "bred", "dealt", "dug", "fed", "fled", "hung",
			"laid", "lent", "lit", "sold", "shot", "slid", "spun", "stuck", "stung", "swept", "swung", "wept", "wound");

	/** Negation and adverbs that can sit inside a verb phrase without changing its form. */
	private static final Pattern FILLERS = Pattern.compile(
			"\\b(not|never|already|just|ever|still|also|always|only|recently|yet|even|really|probably)\\b");
	private static final Pattern PARENS = Pattern.compile("\\([^)]*\\)");
	private static final Pattern SPACES = Pattern.compile("\\s+");

	private static final String TENSE = "grammar.tense.";
	private static final String INFINITIVE = "grammar.gerund_infinitive.infinitive";
	private static final String GERUND = "grammar.gerund_infinitive.gerund";
	private static final String MODAL_SIMPLE = "grammar.modal.simple";
	private static final String MODAL_PERFECT = "grammar.modal.perfect";

	/** code -&gt; base skill, for codes whose base skill is not derived from the code itself. */
	private static final Map<String, String> BASE_SKILL = Map.ofEntries(
			Map.entry("simple_present_passive", TENSE + "simple_present"),
			Map.entry("simple_past_passive", TENSE + "simple_past"),
			Map.entry("present_continuous_passive", TENSE + "present_continuous"),
			Map.entry("past_continuous_passive", TENSE + "past_continuous"),
			Map.entry("present_perfect_passive", TENSE + "present_perfect"),
			Map.entry("past_perfect_passive", TENSE + "past_perfect"),
			Map.entry("future_passive", TENSE + "future_simple"),
			Map.entry("future_perfect_passive", TENSE + "future_perfect"),
			Map.entry("simple_present_or_past", TENSE + "simple_present"));

	private GrammarFormClassifier() {
	}

	/** Splits "must have been / to be referring" into per-blank phrases (lower-case, no parentheses). */
	public static List<String> splitBlanks(String optionText) {
		List<String> parts = new ArrayList<>();
		for (String part : optionText.split("/")) {
			parts.add(normalize(part));
		}
		return parts;
	}

	public static List<FormTag> classifyOption(String optionText) {
		return splitBlanks(optionText).stream().map(GrammarFormClassifier::classify).toList();
	}

	/** Skill keys a correct option exercises: each blank's base skill, plus {@code grammar.passive} if any blank is passive. */
	public static List<String> skillKeysOf(String correctOptionText) {
		Set<String> keys = new LinkedHashSet<>();
		boolean passive = false;
		for (FormTag tag : classifyOption(correctOptionText)) {
			if (tag != null) {
				keys.add(tag.baseSkill());
				passive |= tag.passive();
			}
		}
		if (passive) {
			keys.add(SkillKeys.PASSIVE);
		}
		return List.copyOf(keys);
	}

	/** Classifies one blank's phrase; {@code null} when the phrase is empty. */
	public static FormTag classify(String rawPhrase) {
		String phrase = SPACES.matcher(FILLERS.matcher(foldNegatedAux(normalize(rawPhrase))).replaceAll(" "))
				.replaceAll(" ").trim();
		if (phrase.isEmpty()) {
			return null;
		}

		if (phrase.startsWith("to ")) {
			String rest = phrase.substring(3).trim();
			if (rest.startsWith("have been ") && isPassiveTail(rest.substring(10))) {
				return tag("to_have_been_v3", INFINITIVE, true, null);
			}
			if (rest.startsWith("have ")) {
				return tag("to_have_v3", INFINITIVE, false, null);
			}
			if (rest.startsWith("be being ")) {
				return tag("to_be_being_v3", INFINITIVE, true, null);
			}
			if (rest.startsWith("be ") && rest.endsWith("ing")) {
				return tag("to_be_ving", INFINITIVE, false, null);
			}
			if (rest.startsWith("be ") && isPassiveTail(rest.substring(3))) {
				return tag("to_be_v3", INFINITIVE, true, null);
			}
			return tag("to_v1", INFINITIVE, false, null);
		}

		if (phrase.startsWith("having been ") && isPassiveTail(phrase.substring(12))) {
			return tag("having_been_v3", GERUND, true, null);
		}
		if (phrase.startsWith("having ")) {
			return tag("having_v3", GERUND, false, null);
		}
		if (phrase.startsWith("being ") && isPassiveTail(phrase.substring(6))) {
			return tag("being_v3", GERUND, true, null);
		}

		String firstWord = phrase.split(" ")[0];
		if (FUTURE_AUX.contains(firstWord)) {
			return classifyFuture(phrase.substring(firstWord.length()).trim());
		}

		for (String modal : MODALS) {
			if (modal.equals("need") && !phrase.matches("^need (have|be)\\b.*")) {
				continue; // "need" is a modal only in "need (not) have done / be done"
			}
			if (phrase.equals(modal) || phrase.startsWith(modal + " ")) {
				return classifyModal(modal, phrase.substring(modal.length()).trim());
			}
		}

		return classifyPlainTense(phrase, firstWord);
	}

	private static FormTag classifyModal(String modal, String rest) {
		boolean ing = rest.endsWith("ing");
		if (rest.startsWith("have been ")) {
			String tail = rest.substring(10);
			if (ing) {
				return tag("modal_have_been_ving", MODAL_PERFECT, false, modal);
			}
			if (isPassiveTail(tail)) {
				return tag("modal_have_been_v3", MODAL_PERFECT, true, modal);
			}
		}
		if (rest.equals("have") || rest.startsWith("have ")) {
			return tag("modal_have_v3", MODAL_PERFECT, false, modal);
		}
		if (rest.equals("be being") || rest.startsWith("be being ")) {
			return tag("modal_be_being_v3", MODAL_SIMPLE, true, modal);
		}
		if ((rest.equals("be") || rest.startsWith("be ")) && ing) {
			return tag("modal_be_ving", MODAL_SIMPLE, false, modal);
		}
		if (rest.startsWith("be ") && isPassiveTail(rest.substring(3))) {
			return tag("modal_be_v3", MODAL_SIMPLE, true, modal);
		}
		if (rest.isEmpty()) {
			return tag("modal_bare", MODAL_SIMPLE, false, modal);
		}
		return tag("modal_v1", MODAL_SIMPLE, false, modal);
	}

	/** {@code rest} is what follows "will" / "won't". */
	private static FormTag classifyFuture(String rest) {
		boolean ing = rest.endsWith("ing");
		if (rest.startsWith("have been ") && ing) {
			return tense("future_perfect_continuous", false);
		}
		if (rest.startsWith("have been ") && isPassiveTail(rest.substring(10))) {
			return tense("future_perfect_passive", true);
		}
		if (rest.equals("have") || rest.startsWith("have ")) {
			return tense("future_perfect", false);
		}
		if (rest.startsWith("be ") && ing && !rest.startsWith("be being ")) {
			return tense("future_continuous", false);
		}
		if (rest.startsWith("be ") && isPassiveTail(rest.substring(3))) {
			return tense("future_passive", true);
		}
		return tense("future_simple", false);
	}

	private static FormTag classifyPlainTense(String phrase, String firstWord) {
		if (phrase.matches("^(was|were|did)( .*)?") && !phrase.matches("^(was|were) (being|\\w+ing\\b).*")
				&& !(phrase.matches("^(was|were) .*") && isPassiveTail(phrase.substring(firstWord.length() + 1)))) {
			return tense("simple_past", false);
		}
		if (phrase.matches("^(am|is|are|do|does)( .*)?") && !phrase.matches("^(am|is|are) (being|\\w+ing\\b).*")
				&& !(phrase.matches("^(am|is|are) .*") && isPassiveTail(phrase.substring(firstWord.length() + 1)))) {
			return tense("simple_present", false);
		}
		if (phrase.equals("had")) {
			return tense("simple_past", false);
		}
		if (phrase.equals("has") || phrase.equals("have")) {
			return tense("simple_present", false);
		}
		if (phrase.matches("^(am|is|are) being .*")) {
			return tense("present_continuous_passive", true);
		}
		if (phrase.matches("^(was|were) being .*")) {
			return tense("past_continuous_passive", true);
		}
		if (phrase.matches("^(has|have) been \\w+ing\\b.*")) {
			return tense("present_perfect_continuous", false);
		}
		if (phrase.matches("^had been \\w+ing\\b.*")) {
			return tense("past_perfect_continuous", false);
		}
		if (phrase.matches("^(has|have) been( .*)?")) {
			return phrase.matches("^(has|have) been .*") && isPassiveTail(phrase.substring(phrase.indexOf("been ") + 5))
					? tense("present_perfect_passive", true)
					: tense("present_perfect", false);
		}
		if (phrase.matches("^had been( .*)?")) {
			return phrase.startsWith("had been ") && isPassiveTail(phrase.substring(9))
					? tense("past_perfect_passive", true)
					: tense("past_perfect", false);
		}
		if (phrase.matches("^(has|have) .*")) {
			return tense("present_perfect", false);
		}
		if (phrase.matches("^had .*")) {
			return tense("past_perfect", false);
		}
		if (phrase.matches("^(am|is|are) \\w+ing\\b.*")) {
			return tense("present_continuous", false);
		}
		if (phrase.matches("^(was|were) \\w+ing\\b.*")) {
			return tense("past_continuous", false);
		}
		if (phrase.matches("^(am|is|are) .*")) {
			return tense("simple_present_passive", true);
		}
		if (phrase.matches("^(was|were) .*")) {
			return tense("simple_past_passive", true);
		}
		if (phrase.matches("^\\w+ing( .*)?") && !NOT_GERUND_ING.contains(firstWord)) {
			return tag("ving", GERUND, false, null);
		}

		String lastWord = phrase.substring(phrase.lastIndexOf(' ') + 1);
		if (IRREGULAR_V2.contains(firstWord) || (lastWord.endsWith("ed") && !NOT_PAST_ED.contains(lastWord))) {
			return tense("simple_past", false);
		}
		if (firstWord.endsWith("s")) {
			return tense("simple_present", false);
		}
		if (INVARIANT_V1_V2_VERBS.contains(lastWord)) {
			return tense("simple_present_or_past", false);
		}
		return tense("simple_present", false);
	}

	/**
	 * What follows a form of "be" makes it passive when it is a participle,
	 * i.e. anything except an -ing form, "able to ..." / "going to ...", or
	 * nothing at all ("must be", "had been" are copulas, not passives).
	 */
	private static boolean isPassiveTail(String afterBe) {
		String tail = afterBe.trim();
		if (tail.isEmpty() || tail.startsWith("able") || tail.startsWith("going to") || tail.startsWith("about to")) {
			return false;
		}
		String first = tail.split(" ")[0];
		return !first.endsWith("ing") || NOT_GERUND_ING.contains(first);
	}

	private static String foldNegatedAux(String phrase) {
		StringBuilder out = new StringBuilder();
		for (String word : phrase.replace('\u2019', '\'').split(" ")) {
			if (!out.isEmpty()) {
				out.append(' ');
			}
			out.append(NEGATED_AUX.getOrDefault(word, word));
		}
		return out.toString();
	}

	private static FormTag tense(String code, boolean passive) {
		return tag(code, BASE_SKILL.getOrDefault(code, TENSE + code), passive, null);
	}

	private static FormTag tag(String code, String baseSkill, boolean passive, String modalWord) {
		return new FormTag(code, baseSkill, passive, modalWord);
	}

	private static String normalize(String text) {
		return SPACES.matcher(PARENS.matcher(text == null ? "" : text).replaceAll("")).replaceAll(" ")
				.trim().toLowerCase(Locale.ROOT);
	}
}
