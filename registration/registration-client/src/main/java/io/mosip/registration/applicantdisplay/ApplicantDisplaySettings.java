package io.mosip.registration.applicantdisplay;

import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.stream.Collectors;

import io.mosip.registration.context.ApplicationContext;

/**
 * Configuration of the applicant display, read from the client configuration (synced global parameters, local
 * overrides from the Global Config settings page) with a JVM system property of the same name as a fallback for
 * kiosk or test installs. Read again on every form event, so a change applies to the next registration.
 *
 * <pre>
 * mosip.registration.applicant.display.enabled=false          master switch (default off)
 * mosip.registration.applicant.display.screen=auto            "auto" = a screen other than the operator's window,
 *                                                             or the 1-based number of a screen
 * mosip.registration.applicant.display.window.fallback=false  with a single screen, show it as a normal window
 *                                                             (for testing); otherwise nothing is shown
 * mosip.registration.applicant.display.photo.enabled=true     show the captured face photo (never fingerprint / iris images)
 * mosip.registration.applicant.display.hidden.fields=         comma separated field ids never shown to the applicant
 * mosip.registration.applicant.display.completed.seconds=20   how long the "submitted" screen stays before the welcome screen
 * </pre>
 */
public final class ApplicantDisplaySettings {

	static final String PREFIX = "mosip.registration.applicant.display.";
	static final String ENABLED = PREFIX + "enabled";
	static final String SCREEN = PREFIX + "screen";
	static final String WINDOW_FALLBACK = PREFIX + "window.fallback";
	static final String PHOTO_ENABLED = PREFIX + "photo.enabled";
	static final String HIDDEN_FIELDS = PREFIX + "hidden.fields";
	static final String COMPLETED_SECONDS = PREFIX + "completed.seconds";

	private final boolean enabled;
	private final Integer screenNumber;
	private final boolean windowFallback;
	private final boolean photoEnabled;
	private final Set<String> hiddenFields;
	private final int completedSeconds;

	private ApplicantDisplaySettings(boolean enabled, Integer screenNumber, boolean windowFallback,
			boolean photoEnabled, Set<String> hiddenFields, int completedSeconds) {
		this.enabled = enabled;
		this.screenNumber = screenNumber;
		this.windowFallback = windowFallback;
		this.photoEnabled = photoEnabled;
		this.hiddenFields = hiddenFields;
		this.completedSeconds = completedSeconds;
	}

	public static ApplicantDisplaySettings load() {
		return new ApplicantDisplaySettings(
				bool(ENABLED, false),
				screenNumber(value(SCREEN)),
				bool(WINDOW_FALLBACK, false),
				bool(PHOTO_ENABLED, true),
				list(value(HIDDEN_FIELDS)),
				integer(COMPLETED_SECONDS, 20, 3, 600));
	}

	/** whether the feature is switched on */
	public boolean isEnabled() {
		return enabled;
	}

	/** 1-based screen number, or null for automatic choice */
	public Integer getScreenNumber() {
		return screenNumber;
	}

	public boolean isWindowFallback() {
		return windowFallback;
	}

	public boolean isPhotoEnabled() {
		return photoEnabled;
	}

	public Set<String> getHiddenFields() {
		return hiddenFields;
	}

	public int getCompletedSeconds() {
		return completedSeconds;
	}

	private static String value(String key) {
		String value = null;
		try {
			value = ApplicationContext.getStringValueFromApplicationMap(key);
		} catch (RuntimeException ignored) {
			// configuration not loaded yet
		}
		if (value == null || value.isBlank() || "null".equals(value)) {
			value = System.getProperty(key);
		}
		return value == null ? null : value.trim();
	}

	private static boolean bool(String key, boolean fallback) {
		String value = value(key);
		if (value == null || value.isEmpty()) {
			return fallback;
		}
		return "true".equalsIgnoreCase(value) || "y".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value);
	}

	private static int integer(String key, int fallback, int min, int max) {
		String value = value(key);
		try {
			return value == null ? fallback : Math.max(min, Math.min(max, Integer.parseInt(value)));
		} catch (NumberFormatException exception) {
			return fallback;
		}
	}

	private static Integer screenNumber(String value) {
		if (value == null || value.isEmpty() || "auto".equalsIgnoreCase(value)) {
			return null;
		}
		try {
			int number = Integer.parseInt(value);
			return number >= 1 ? number : null;
		} catch (NumberFormatException exception) {
			return null;
		}
	}

	private static Set<String> list(String value) {
		if (value == null || value.isEmpty()) {
			return Collections.emptySet();
		}
		return Arrays.stream(value.split(",")).map(String::trim).filter(id -> !id.isEmpty())
				.collect(Collectors.toUnmodifiableSet());
	}
}
