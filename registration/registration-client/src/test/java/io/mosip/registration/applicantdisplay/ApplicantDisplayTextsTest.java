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
	public void usesTheApplicantsLanguageFromItsOwnBundle() {
		// MOSIP codes are ISO 639-3; the bundles are named by ISO 639-1
		assertEquals("\u0DC3\u0DCF\u0DAF\u0DBB\u0DBA\u0DD9\u0DB1\u0DCA \u0DB4\u0DD2\u0DC5\u0DD2\u0D9C\u0DB1\u0DD2\u0DB8\u0DD4",
				ApplicantDisplayTexts.text("sin", ApplicantDisplayTexts.WELCOME));
		assertEquals("\u0B86\u0BB3\u0BCD\u0B95\u0BBE\u0B9F\u0BCD\u0B9F\u0BBF \u0BB5\u0BBF\u0BB0\u0BB2\u0BCD",
				ApplicantDisplayTexts.text("tam", ApplicantDisplayTexts.PART + "leftIndex"));
		assertEquals("Main gauche", ApplicantDisplayTexts.text("fra", ApplicantDisplayTexts.MODALITY + "FINGERPRINT_SLAB_LEFT"));
		assertEquals("Index Finger", ApplicantDisplayTexts.text("eng", ApplicantDisplayTexts.PART + "rightIndex"));
	}

	@Test
	public void fallsBackToEnglishAndFormatsArguments() {
		// no label bundles are loaded in a unit test
		assertEquals("Welcome", ApplicantDisplayTexts.text("xyz", ApplicantDisplayTexts.WELCOME));
		assertEquals("Step 2 of 5", ApplicantDisplayTexts.text("xyz", ApplicantDisplayTexts.STEP_PROGRESS, 2, 5));
		assertEquals(List.of("Age: 34"), ApplicantDisplayTexts.texts(List.of("xyz", "abc"), ApplicantDisplayTexts.AGE, "34"));
	}
}
