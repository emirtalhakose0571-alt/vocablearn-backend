package com.vocablearn.core.learning;

/**
 * Builds "kind:ref" keys for one concrete learnable concept
 * ({@code vocab:412}, {@code conj:17}, {@code modal:9}, {@code form:past_perfect},
 * {@code mword:must}). Confusion pairs and per-concept state use these.
 */
public final class ConceptKeys {

	public static final String VOCAB = "vocab";
	public static final String CONJUNCTION = "conj";
	public static final String MODAL = "modal";
	public static final String FORM = "form";
	public static final String MODAL_WORD = "mword";

	private ConceptKeys() {
	}

	public static String vocab(Long id) {
		return VOCAB + ":" + id;
	}

	public static String conjunction(Long id) {
		return CONJUNCTION + ":" + id;
	}

	public static String modal(Long id) {
		return MODAL + ":" + id;
	}

	public static String form(String code) {
		return FORM + ":" + code;
	}

	public static String modalWord(String modal) {
		return MODAL_WORD + ":" + modal;
	}

	/** Text before ':' ({@code vocab:412} -&gt; {@code vocab}). */
	public static String kindOf(String key) {
		int colon = key.indexOf(':');
		return colon < 0 ? key : key.substring(0, colon);
	}

	/** Numeric id after ':', or {@code null} when the reference is not a number (form/mword). */
	public static Long idOf(String key) {
		int colon = key.indexOf(':');
		if (colon < 0) {
			return null;
		}
		try {
			return Long.valueOf(key.substring(colon + 1));
		} catch (NumberFormatException e) {
			return null;
		}
	}
}
