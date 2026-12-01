package io.mosip.registration.applicantdisplay;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;

import io.mosip.registration.constants.RegistrationConstants;
import io.mosip.registration.context.ApplicationContext;

/**
 * Texts of the applicant display, from the client's label bundles ({@code applicantDisplay.*} keys and a few
 * existing ones) with English fallbacks, so a language without the keys still shows something sensible.
 */
final class ApplicantDisplayTexts {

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
	static final String STEP_PROGRESS = "stepProgress";

	private static final Map<String, String> ENGLISH = Map.ofEntries(
			Map.entry(WELCOME, "Welcome"),
			Map.entry(WELCOME_HINT, "Your details will appear here as the officer enters them."),
			Map.entry(REVIEW_TITLE, "Please check your details"),
			Map.entry(REVIEW_HINT, "Tell the officer if anything is wrong."),
			Map.entry(NOT_ENTERED, "Not entered yet"),
			Map.entry(ENTERING, "Being entered"),
			Map.entry(YES, "Yes"),
			Map.entry(NO, "No"),
			Map.entry(SCANNED, "Scanned"),
			Map.entry(NOT_SCANNED, "Not scanned yet"),
			Map.entry(REFERENCE, "Reference number: {0}"),
			Map.entry(CAPTURED, "Captured"),
			Map.entry(NOT_CAPTURED, "Not captured yet"),
			Map.entry(EXCEPTIONS, "Could not be captured: {0}"),
			Map.entry(AGE, "Age: {0}"),
			Map.entry(PREVIEW_TITLE, "Review all your details"),
			Map.entry(PREVIEW_HINT, "The officer is checking everything with you before submitting."),
			Map.entry(AUTH_TITLE, "Almost done"),
			Map.entry(AUTH_HINT, "The officer is confirming your registration."),
			Map.entry(COMPLETED_TITLE, "Registration submitted"),
			Map.entry(COMPLETED_ID, "Application ID"),
			Map.entry(COMPLETED_HINT, "Please collect your acknowledgement from the officer."),
			Map.entry(STEP_PROGRESS, "Step {0} of {1}"));

	private ApplicantDisplayTexts() {
	}

	/** the text in one language */
	static String text(String language, String key, Object... arguments) {
		String pattern = null;
		try {
			ResourceBundle bundle = ApplicationContext.getBundle(language, RegistrationConstants.LABELS);
			if (bundle != null && bundle.containsKey(key)) {
				pattern = bundle.getString(key);
			}
		} catch (RuntimeException ignored) {
			// no bundle for this language
		}
		if (pattern == null || pattern.isBlank()) {
			pattern = ENGLISH.getOrDefault(key, key);
		}
		return arguments.length == 0 ? pattern : MessageFormat.format(pattern.replace("'", "''"), arguments);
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
