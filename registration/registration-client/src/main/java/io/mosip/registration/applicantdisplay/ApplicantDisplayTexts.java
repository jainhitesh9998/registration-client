package io.mosip.registration.applicantdisplay;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

import com.neovisionaries.i18n.LanguageAlpha3Code;

import io.mosip.registration.constants.RegistrationConstants;
import io.mosip.registration.context.ApplicationContext;

/**
 * Texts of the applicant display. Looked up per language in this order: the client's label bundle for that
 * language (so a country can override any key), the feature's own {@code applicantdisplay_<lang>.properties}
 * (English, French, Arabic, Sinhala and Tamil are included), then English. The applicant's screen is therefore in
 * the applicant's languages even where the operator's screens have no translation.
 */
final class ApplicantDisplayTexts {

	private static final String BUNDLE = "applicantdisplay";
	private static final ResourceBundle.Control NO_FALLBACK = ResourceBundle.Control
			.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

	static final String WELCOME = "applicantDisplay.welcome";
	static final String WELCOME_HINT = "applicantDisplay.welcomeHint";
	static final String REVIEW_TITLE = "applicantDisplay.reviewTitle";
	static final String REVIEW_HINT = "applicantDisplay.reviewHint";
	static final String NOT_ENTERED = "applicantDisplay.notEntered";
	static final String ENTERING = "applicantDisplay.entering";
	static final String YES = "applicantDisplay.yes";
	static final String NO = "applicantDisplay.no";
	static final String SCANNED = "applicantDisplay.scanned";
	static final String NOT_SCANNED = "applicantDisplay.notScanned";
	static final String REFERENCE = "applicantDisplay.reference";
	static final String CAPTURED = "applicantDisplay.captured";
	static final String NOT_CAPTURED = "applicantDisplay.notCaptured";
	static final String EXCEPTIONS = "applicantDisplay.exceptions";
	static final String AGE = "applicantDisplay.age";
	static final String PREVIEW_TITLE = "applicantDisplay.previewTitle";
	static final String PREVIEW_HINT = "applicantDisplay.previewHint";
	static final String AUTH_TITLE = "applicantDisplay.authTitle";
	static final String AUTH_HINT = "applicantDisplay.authHint";
	static final String COMPLETED_TITLE = "applicantDisplay.completedTitle";
	static final String COMPLETED_ID = "applicantDisplay.completedId";
	static final String COMPLETED_HINT = "applicantDisplay.completedHint";
	static final String REVIEW_STEP = "applicantDisplay.reviewStep";
	static final String STEP_PROGRESS = "applicantDisplay.stepProgress";
	/** prefix of a biometric modality name (FACE, FINGERPRINT_SLAB_LEFT, ...) */
	static final String MODALITY = "applicantDisplay.modality.";
	/** prefix of a finger / eye / face name (leftIndex, rightEye, ...) */
	static final String PART = "applicantDisplay.part.";

	private ApplicantDisplayTexts() {
	}

	/** the text in one language */
	static String text(String language, String key, Object... arguments) {
		String pattern = fromClientLabels(language, key);
		if (pattern == null) {
			pattern = fromOwnBundle(locale(language), key, true);
		}
		if (pattern == null) {
			pattern = fromOwnBundle(Locale.ROOT, key, false);
		}
		if (pattern == null) {
			pattern = key;
		}
		return arguments.length == 0 ? pattern : MessageFormat.format(pattern.replace("'", "''"), arguments);
	}

	private static String fromClientLabels(String language, String key) {
		try {
			ResourceBundle bundle = ApplicationContext.getBundle(language, RegistrationConstants.LABELS);
			if (bundle != null && bundle.containsKey(key) && !bundle.getString(key).isBlank()) {
				return bundle.getString(key);
			}
		} catch (RuntimeException ignored) {
			// no client bundle for this language
		}
		return null;
	}

	/** with exactLanguage, only a bundle of that language counts (not the English base it falls back to) */
	private static String fromOwnBundle(Locale locale, String key, boolean exactLanguage) {
		if (locale == null) {
			return null;
		}
		try {
			ResourceBundle bundle = ResourceBundle.getBundle(BUNDLE, locale, ApplicantDisplayTexts.class.getClassLoader(),
					NO_FALLBACK);
			if (exactLanguage && !bundle.getLocale().getLanguage().equals(locale.getLanguage())) {
				return null;
			}
			return bundle.containsKey(key) ? bundle.getString(key) : null;
		} catch (MissingResourceException exception) {
			return null;
		}
	}

	/** MOSIP language codes are ISO 639-3 (eng, sin, tam); bundles use ISO 639-1 (en, si, ta) */
	private static Locale locale(String language) {
		if (language == null || language.isBlank()) {
			return null;
		}
		LanguageAlpha3Code code = LanguageAlpha3Code.getByCodeIgnoreCase(language);
		if (code != null && code.getAlpha2() != null) {
			return new Locale(code.getAlpha2().name());
		}
		return new Locale(language.length() > 2 ? language.substring(0, 2) : language);
	}

	/** the text in each language, without repeats (a language falling back to English adds nothing new) */
	static List<String> texts(List<String> languages, String key, Object... arguments) {
		List<String> texts = new ArrayList<>();
		for (String language : languages) {
			String text = text(language, key, arguments);
			if (!texts.contains(text)) {
				texts.add(text);
			}
		}
		return texts;
	}

	/** a label from a per-language map, in the first language that has one */
	static String pick(Map<String, String> labels, List<String> languages) {
		if (labels == null || labels.isEmpty()) {
			return "";
		}
		for (String language : languages) {
			String label = labels.get(language);
			if (label != null && !label.isBlank()) {
				return label;
			}
		}
		return labels.values().stream().filter(label -> label != null && !label.isBlank()).findFirst().orElse("");
	}

	/** labels from a per-language map in every language, primary first, without repeats */
	static List<String> all(Map<String, String> labels, List<String> languages) {
		List<String> all = new ArrayList<>();
		if (labels != null) {
			for (String language : languages) {
				String label = labels.get(language);
				if (label != null && !label.isBlank() && !all.contains(label)) {
					all.add(label);
				}
			}
		}
		if (all.isEmpty()) {
			String any = pick(labels, languages);
			if (!any.isEmpty()) {
				all.add(any);
			}
		}
		return all;
	}

	/** the language's own name, as the form's language tags show it ("English", "සිංහල"), else its code */
	static String languageName(String language) {
		try {
			ResourceBundle bundle = ApplicationContext.getBundle(language, RegistrationConstants.LABELS);
			if (bundle != null && bundle.containsKey("language") && !bundle.getString("language").isBlank()) {
				return bundle.getString("language");
			}
		} catch (RuntimeException ignored) {
			// no bundle for this language
		}
		return language.toUpperCase();
	}

	static boolean isRightToLeft(String language) {
		try {
			return language != null && ApplicationContext.getInstance().isLanguageRightToLeft(language);
		} catch (RuntimeException exception) {
			return false;
		}
	}
}
