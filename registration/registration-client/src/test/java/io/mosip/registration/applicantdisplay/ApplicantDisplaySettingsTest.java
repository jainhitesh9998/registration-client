package io.mosip.registration.applicantdisplay;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.After;
import org.junit.Test;

import io.mosip.registration.context.ApplicationContext;

public class ApplicantDisplaySettingsTest {

	private static final List<String> KEYS = List.of(ApplicantDisplaySettings.ENABLED, ApplicantDisplaySettings.SCREEN,
			ApplicantDisplaySettings.WINDOW_FALLBACK, ApplicantDisplaySettings.PHOTO_ENABLED,
			ApplicantDisplaySettings.HIDDEN_FIELDS, ApplicantDisplaySettings.COMPLETED_SECONDS);

	private Map<String, Object> config() {
		return ApplicationContext.getInstance().getApplicationMap();
	}

	@After
	public void clear() {
		KEYS.forEach(key -> {
			config().remove(key);
			System.clearProperty(key);
		});
	}

	@Test
	public void offByDefaultWithSafeDefaults() {
		ApplicantDisplaySettings settings = ApplicantDisplaySettings.load();
		assertFalse(settings.isEnabled());
		assertNull(settings.getScreenNumber());
		assertFalse(settings.isWindowFallback());
		assertTrue(settings.isPhotoEnabled());
		assertTrue(settings.getHiddenFields().isEmpty());
		assertEquals(20, settings.getCompletedSeconds());
	}

	@Test
	public void readsConfiguredValues() {
		config().put(ApplicantDisplaySettings.ENABLED, "true");
		config().put(ApplicantDisplaySettings.SCREEN, "2");
		config().put(ApplicantDisplaySettings.WINDOW_FALLBACK, "Y");
		config().put(ApplicantDisplaySettings.PHOTO_ENABLED, "false");
		config().put(ApplicantDisplaySettings.HIDDEN_FIELDS, " phone, email ,,");
		config().put(ApplicantDisplaySettings.COMPLETED_SECONDS, "45");

		ApplicantDisplaySettings settings = ApplicantDisplaySettings.load();
		assertTrue(settings.isEnabled());
		assertEquals(Integer.valueOf(2), settings.getScreenNumber());
		assertTrue(settings.isWindowFallback());
		assertFalse(settings.isPhotoEnabled());
		assertEquals(Set.of("phone", "email"), settings.getHiddenFields());
		assertEquals(45, settings.getCompletedSeconds());
	}

	@Test
	public void invalidValuesFallBack() {
		config().put(ApplicantDisplaySettings.SCREEN, "second");
		config().put(ApplicantDisplaySettings.COMPLETED_SECONDS, "soon");
		assertNull(ApplicantDisplaySettings.load().getScreenNumber());
		assertEquals(20, ApplicantDisplaySettings.load().getCompletedSeconds());

		config().put(ApplicantDisplaySettings.SCREEN, "0");
		config().put(ApplicantDisplaySettings.COMPLETED_SECONDS, "100000");
		assertNull(ApplicantDisplaySettings.load().getScreenNumber());
		assertEquals(600, ApplicantDisplaySettings.load().getCompletedSeconds());

		config().put(ApplicantDisplaySettings.SCREEN, "auto");
		assertNull(ApplicantDisplaySettings.load().getScreenNumber());
	}

	@Test
	public void systemPropertyIsAFallbackOnly() {
		System.setProperty(ApplicantDisplaySettings.ENABLED, "true");
		assertTrue(ApplicantDisplaySettings.load().isEnabled());

		config().put(ApplicantDisplaySettings.ENABLED, "false");
		assertFalse(ApplicantDisplaySettings.load().isEnabled());
	}
}
