package com.vocablearn.resources;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PDF'ten çıkarılmış düz metni kural tabanlı olarak öğrenilebilir parçalara
 * ayırır (AI yok, saf fonksiyon):
 * <ol>
 * <li><b>Soru kitapçığı</b>: "12. ... A) ... B) ... C) ... D) ... E) ..."
 * blokları; doğru cevap "Cevap anahtarı" bölümünden ("12-C", "12. C") veya
 * blok içindeki "Cevap: C" satırından. Cevabı bulunamayan soru atlanır.</li>
 * <li><b>Kelime listesi</b>: "abandon - terk etmek", "abandon: terk etmek",
 * "abandon (v) = vazgeçmek" gibi satırlar.</li>
 * <li><b>Okuma metni</b>: geri kalan İngilizce düzyazı; paragraf ve cümlelere
 * bölünür. Bu cümleler şablon motorunda boşluk doldurma kaynağı olur.</li>
 * </ol>
 */
public final class ResourceTextParser {

	public record Word(String term, String meaning, String example) {
	}

	public record Question(int number, String prompt, List<String> options, String correct) {
	}

	public record Parsed(List<Word> words, List<List<String>> paragraphs, List<Question> questions,
			int unansweredQuestions, boolean truncated) {

		public int sentenceCount() {
			return paragraphs.stream().mapToInt(List::size).sum();
		}

		public boolean isEmpty() {
			return words.isEmpty() && paragraphs.isEmpty() && questions.isEmpty();
		}
	}

	static final int MAX_WORDS = 600;
	static final int MAX_SENTENCES = 500;
	static final int MAX_QUESTIONS = 400;

	private static final Pattern Q_START = Pattern.compile("^\\s*(\\d{1,3})\\s*[.)]\\s+(\\S.*)$");
	private static final Pattern KEY_HEADER = Pattern.compile(
			"(?iu)^\\s*(cevap\\s*anahtar[ıi]|answer\\s*key|cevaplar|answers|yan[ıi]t\\s*anahtar[ıi])\\b[\\s:.\\-]*(.*)$");
	private static final Pattern KEY_PAIR = Pattern.compile("(\\d{1,3})\\s*[.)\\-:]?\\s*([A-E])(?![A-Za-z])");
	private static final Pattern KEY_LINE = Pattern
			.compile("^(\\s*\\d{1,3}\\s*[.)\\-:]?\\s*[A-E](?![A-Za-z])[\\s,;|/]*)+$");
	private static final Pattern INLINE_ANSWER = Pattern
			.compile("(?iu)\\b(?:doğru\\s*cevap|cevap|answer|yan[ıi]t)\\s*[:=\\-]?\\s*\\(?([A-E])\\)?(?![A-Za-z])");
	private static final Pattern[] OPTION_MARK = new Pattern[5];
	private static final Pattern WORD_LINE = Pattern.compile("^\\s*(?:\\d{1,4}\\s*[.)\\-]\\s*)?"
			+ "([A-Za-z][A-Za-z'\\- ]{0,40}?[A-Za-z])\\s*(?:\\((?:[a-z]{1,6}\\.?)\\)\\s*)?"
			+ "(?:\\s[-–—]\\s|\\s*[:=]\\s*|\\t+|\\s{3,})\\s*(\\S.{0,120})$");
	private static final Pattern TURKISH = Pattern.compile("[çğıöşüÇĞİÖŞÜ]");
	private static final Pattern ENGLISH_HINT = Pattern
			.compile("(?i)\\b(the|a|an|of|to|is|are|was|were|and|in|that|it|for|with|be|has|have)\\b");
	private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?][\"')\\]]?)\\s+(?=[\"'(\\[]?[A-Z0-9])");
	private static final Set<String> ABBREVIATIONS = Set.of("mr.", "mrs.", "ms.", "dr.", "prof.", "st.", "e.g.", "i.e.",
			"etc.", "vs.", "u.s.", "u.k.", "no.", "fig.", "approx.", "jr.", "sr.", "inc.", "co.", "ca.", "c.");

	static {
		for (int i = 0; i < 5; i++) {
			OPTION_MARK[i] = Pattern.compile("(?<![A-Za-z0-9])\\(?" + (char) ('A' + i) + "\\)\\s*");
		}
	}

	private ResourceTextParser() {
	}

	/** Ligatürleri, tırnakları ve boşluk işaretlerini sadeleştirir; sınav boşlukları "----" olur. */
	static String normalize(String text) {
		String s = text.replace("\r\n", "\n").replace('\r', '\n').replace("­", "").replace("ﬁ", "fi")
				.replace("ﬂ", "fl").replace('’', '\'').replace('‘', '\'').replace('“', '"')
				.replace('”', '"').replace(' ', ' ').replace("\f", "\n");
		s = s.replaceAll("_{3,}|-{3,}|…{2,}|\\.{5,}", "----");
		return s;
	}

	public static Parsed parse(String rawText) {
		List<String> lines = new ArrayList<>(List.of(normalize(rawText == null ? "" : rawText).split("\n", -1)));
		boolean[] used = new boolean[lines.size()];

		Map<Integer, String> key = readAnswerKey(lines, used);
		List<Question> questions = new ArrayList<>();
		int unanswered = readQuestions(lines, used, key, questions);
		List<Word> rawWords = readWords(lines, used);
		List<List<String>> paragraphs = readProse(lines, used);

		boolean truncated = false;
		if (questions.size() > MAX_QUESTIONS) {
			questions = new ArrayList<>(questions.subList(0, MAX_QUESTIONS));
			truncated = true;
		}
		int total = 0;
		List<List<String>> capped = new ArrayList<>();
		for (List<String> p : paragraphs) {
			if (total + p.size() > MAX_SENTENCES) {
				truncated = true;
				if (total < MAX_SENTENCES) {
					capped.add(p.subList(0, MAX_SENTENCES - total));
				}
				break;
			}
			capped.add(p);
			total += p.size();
		}
		if (rawWords.size() > MAX_WORDS) {
			rawWords = rawWords.subList(0, MAX_WORDS);
			truncated = true;
		}

		List<String> exampleSource = new ArrayList<>();
		capped.forEach(exampleSource::addAll);
		questions.forEach(q -> exampleSource.add(q.prompt()));
		List<Word> words = new ArrayList<>();
		for (Word w : rawWords) {
			words.add(new Word(w.term(), w.meaning(), findExample(w.term(), exampleSource)));
		}
		return new Parsed(List.copyOf(words), List.copyOf(capped), List.copyOf(questions), unanswered, truncated);
	}

	// ---- answer key ----------------------------------------------------------------------

	private static Map<Integer, String> readAnswerKey(List<String> lines, boolean[] used) {
		Map<Integer, String> key = new HashMap<>();
		boolean inKey = false;
		for (int i = 0; i < lines.size(); i++) {
			String line = lines.get(i);
			Matcher header = KEY_HEADER.matcher(line);
			if (header.matches()) {
				inKey = true;
				used[i] = true;
				addPairs(header.group(2), key);
				continue;
			}
			if (line.isBlank()) {
				continue;
			}
			if (KEY_LINE.matcher(line).matches()) {
				used[i] = true;
				addPairs(line, key);
			} else if (inKey && line.length() <= 120 && KEY_PAIR.matcher(line).find()
					&& !line.matches(".*[a-z]{4,}.*")) {
				used[i] = true;
				addPairs(line, key);
			} else {
				inKey = false;
			}
		}
		return key;
	}

	private static void addPairs(String text, Map<Integer, String> key) {
		Matcher m = KEY_PAIR.matcher(text);
		while (m.find()) {
			key.putIfAbsent(Integer.parseInt(m.group(1)), m.group(2));
		}
	}

	// ---- questions -----------------------------------------------------------------------

	private static int readQuestions(List<String> lines, boolean[] used, Map<Integer, String> key,
			List<Question> out) {
		int unanswered = 0;
		int i = 0;
		while (i < lines.size()) {
			Matcher start = used[i] ? null : Q_START.matcher(lines.get(i));
			if (start == null || !start.matches()) {
				i++;
				continue;
			}
			int number = Integer.parseInt(start.group(1));
			StringBuilder block = new StringBuilder(lines.get(i).substring(start.start(2)));
			int end = i + 1;
			boolean sawE = OPTION_MARK[4].matcher(block).find();
			while (end < lines.size() && !used[end]) {
				String next = lines.get(end);
				if (Q_START.matcher(next).matches()) {
					break;
				}
				if (sawE && INLINE_ANSWER.matcher(next.strip()).lookingAt()) {
					block.append(' ').append(next.strip());
					end++;
					break;
				}
				if (sawE && (next.isBlank() || !Character.isLowerCase(next.stripLeading().codePointAt(0)))) {
					break;
				}
				if (!next.isBlank()) {
					block.append(' ').append(next.strip());
					sawE = sawE || OPTION_MARK[4].matcher(next).find();
				}
				end++;
			}
			Question q = toQuestion(number, block.toString(), key);
			if (q != null) {
				for (int k = i; k < end; k++) {
					used[k] = true;
				}
				if (q.correct() == null) {
					unanswered++;
				} else {
					out.add(q);
				}
				i = end;
			} else {
				i++;
			}
		}
		return unanswered;
	}

	/** Bloğun A)–E) seçeneklerini sırayla bulur; beşi de yoksa null (soru değildir). */
	static Question toQuestion(int number, String block, Map<Integer, String> key) {
		int[] starts = new int[5];
		int[] textStarts = new int[5];
		int from = 0;
		for (int i = 0; i < 5; i++) {
			Matcher m = OPTION_MARK[i].matcher(block);
			if (!m.find(from)) {
				return null;
			}
			starts[i] = m.start();
			textStarts[i] = m.end();
			from = m.end();
		}
		String prompt = clean(block.substring(0, starts[0]));
		if (prompt.length() < 8) {
			return null;
		}
		List<String> options = new ArrayList<>();
		String inline = null;
		for (int i = 0; i < 5; i++) {
			int stop = i < 4 ? starts[i + 1] : block.length();
			String text = block.substring(textStarts[i], stop);
			if (i == 4) {
				Matcher a = INLINE_ANSWER.matcher(text);
				if (a.find()) {
					inline = a.group(1).toUpperCase(Locale.ROOT);
					text = text.substring(0, a.start());
				}
			}
			text = clean(text);
			if (text.isEmpty()) {
				return null;
			}
			options.add(text);
		}
		String correct = inline != null ? inline : key.get(number);
		return new Question(number, prompt, List.copyOf(options), correct);
	}

	// ---- word list -----------------------------------------------------------------------

	private static List<Word> readWords(List<String> lines, boolean[] used) {
		Map<Integer, Word> candidates = new LinkedHashMap<>();
		int turkishCount = 0;
		for (int i = 0; i < lines.size(); i++) {
			if (used[i]) {
				continue;
			}
			Matcher m = WORD_LINE.matcher(lines.get(i));
			if (!m.matches()) {
				continue;
			}
			String term = m.group(1).trim().replaceAll("\\s+", " ");
			String meaning = clean(m.group(2));
			if (term.split(" ").length > 4 || meaning.isEmpty() || meaning.split("\\s+").length > 12
					|| meaning.contains("----")) {
				continue;
			}
			if (TURKISH.matcher(meaning).find()) {
				turkishCount++;
			}
			candidates.put(i, new Word(term, truncate(meaning, 250), null));
		}
		// Tek tük eşleşme düzyazıdaki "X: Y" olabilir; liste gibi görünmüyorsa yalnızca Türkçe anlamlıları al.
		boolean listLike = candidates.size() >= 3 || turkishCount == candidates.size();
		List<Word> out = new ArrayList<>();
		Set<String> seen = new java.util.HashSet<>();
		for (Map.Entry<Integer, Word> e : candidates.entrySet()) {
			Word w = e.getValue();
			if (!listLike && !TURKISH.matcher(w.meaning()).find()) {
				continue;
			}
			used[e.getKey()] = true;
			if (seen.add(w.term().toLowerCase(Locale.ROOT))) {
				out.add(w);
			}
		}
		return out;
	}

	// ---- prose ---------------------------------------------------------------------------

	private static List<List<String>> readProse(List<String> lines, boolean[] used) {
		int maxLen = 0;
		for (int i = 0; i < lines.size(); i++) {
			if (!used[i]) {
				maxLen = Math.max(maxLen, lines.get(i).strip().length());
			}
		}
		List<String> paragraphTexts = new ArrayList<>();
		StringBuilder current = new StringBuilder();
		for (int i = 0; i < lines.size(); i++) {
			String line = lines.get(i).strip();
			boolean skip = used[i] || line.isEmpty() || line.matches("[\\d\\s\\-–/|.]+")
					|| !line.matches(".*\\p{Ll}.*");
			if (skip) {
				if (current.length() > 0 && (used[i] || line.isEmpty())) {
					paragraphTexts.add(current.toString());
					current.setLength(0);
				}
				continue;
			}
			if (current.length() > 0) {
				if (current.charAt(current.length() - 1) == '-' && Character.isLowerCase(line.codePointAt(0))) {
					current.setLength(current.length() - 1);
				} else {
					current.append(' ');
				}
			}
			current.append(line);
			// Kısa ve cümle sonuyla biten satır: muhtemelen paragraf sonu.
			if (line.matches(".*[.!?][\"')]?$") && line.length() < maxLen * 0.6) {
				paragraphTexts.add(current.toString());
				current.setLength(0);
			}
		}
		if (current.length() > 0) {
			paragraphTexts.add(current.toString());
		}

		List<List<String>> paragraphs = new ArrayList<>();
		for (String text : paragraphTexts) {
			List<String> sentences = new ArrayList<>();
			for (String s : splitSentences(text)) {
				if (isEnglishSentence(s)) {
					sentences.add(s);
				}
			}
			for (int k = 0; k < sentences.size(); k += 6) {
				paragraphs.add(List.copyOf(sentences.subList(k, Math.min(sentences.size(), k + 6))));
			}
		}
		return paragraphs;
	}

	static List<String> splitSentences(String text) {
		List<String> out = new ArrayList<>();
		String[] parts = SENTENCE_END.split(text.replaceAll("\\s+", " ").trim());
		StringBuilder pending = new StringBuilder();
		for (String part : parts) {
			if (pending.length() > 0) {
				pending.append(' ');
			}
			pending.append(part);
			String lastWord = part.substring(part.lastIndexOf(' ') + 1).toLowerCase(Locale.ROOT);
			boolean abbreviation = ABBREVIATIONS.contains(lastWord) || lastWord.matches("[a-z]\\.");
			if (!abbreviation) {
				out.add(pending.toString().trim());
				pending.setLength(0);
			}
		}
		if (pending.length() > 0) {
			out.add(pending.toString().trim());
		}
		return out;
	}

	static boolean isEnglishSentence(String s) {
		String[] tokens = s.split("\\s+");
		if (tokens.length < 4 || tokens.length > 70 || s.length() > 500) {
			return false;
		}
		if (TURKISH.matcher(s).find() || !ENGLISH_HINT.matcher(s).find()) {
			return false;
		}
		long letters = s.chars().filter(Character::isLetter).count();
		return letters >= s.length() * 0.6;
	}

	private static String findExample(String term, List<String> sentences) {
		Pattern p = Pattern.compile("(?i)\\b" + Pattern.quote(term) + "\\w{0,3}\\b");
		for (String s : sentences) {
			if (!s.contains("----") && p.matcher(s).find()) {
				return s;
			}
		}
		return null;
	}

	private static String clean(String s) {
		return s.replaceAll("\\s+", " ").trim();
	}

	private static String truncate(String s, int max) {
		return s.length() <= max ? s : s.substring(0, max);
	}
}
