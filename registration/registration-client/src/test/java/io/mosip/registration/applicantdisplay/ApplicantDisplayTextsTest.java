package io.mosip.registration.applicantdisplay;

import static org.junit.Assert.assertEquals;

import java.util.List;
import java.util.Map;

import org.junit.Test;

public class ApplicantDisplayTextsTest {

	private static final List<String> LANGUAGES = List.of("fra", "eng");

	@Test
	public void picksTheFirstLanguageThatHasALabel() {
		assertEquals("Nom", ApplicantDisplayTexts.pick(Map.of("eng", "Name", "fra", "Nom"), LANGUAGES));
		assertEquals("Name", ApplicantDisplayTexts.pick(Map.of("eng", "Name", "fra", " "), LANGUAGES));
		assertEquals("Nombre", ApplicantDisplayTexts.pick(Map.of("spa", "Nombre"), LANGUAGES));
		assertEquals("", ApplicantDisplayTexts.pick(null, LANGUAGES));
	}

	@Test
	public void listsEveryLanguageOnceInApplicantOrder() {
		assertEquals(List.of("Nom", "Name"),
				ApplicantDisplayTexts.all(Map.of("eng", "Name", "fra", "Nom", "ara", "x"), LANGUAGES));
		assertEquals(List.of("Name"), ApplicantDisplayTexts.all(Map.of("eng", "Name", "fra", "Name"), LANGUAGES));
		assertEquals(List.of("Nombre"), ApplicantDisplayTexts.all(Map.of("spa", "Nombre"), LANGUAGES));
	}

	@Test
	public void fallsBackToEnglishAndFormatsArguments() {
		// no label bundles are loaded in a unit test
		assertEquals("Welcome", ApplicantDisplayTexts.text("xyz", ApplicantDisplayTexts.WELCOME));
		assertEquals("Step 2 of 5", ApplicantDisplayTexts.text("xyz", ApplicantDisplayTexts.STEP_PROGRESS, 2, 5));
		assertEquals(List.of("Age: 34"), ApplicantDisplayTexts.texts(List.of("xyz", "abc"), ApplicantDisplayTexts.AGE, "34"));
	}
}
