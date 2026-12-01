package io.mosip.registration.applicantdisplay;

import java.util.List;
import java.util.Map;

/**
 * Immutable, read-only picture of the registration form at one moment, in the terms the applicant sees: steps,
 * groups of fields with their labels and the values that will be recorded. Built by {@link ApplicantFormReader}
 * (the only class that knows the form) and drawn by {@link ApplicantDisplayView} (which knows nothing about the
 * form). Only fields visible on the operator's form are included.
 *
 * @param registrationId registration the snapshot belongs to
 * @param languages      languages chosen for the applicant, first one is the primary language
 * @param processLabel   name of the process (New Registration, Update UIN, ...) per language
 * @param steps          every step of the form in order, then the review (preview) step; the operator's own
 *                       authentication is not a step of the applicant's
 * @param currentStep    index into steps of the step the operator is on, or -1 when unknown
 * @param groups         the fields of the current step, grouped like the form groups them (empty on preview / auth)
 * @param focusedFieldId field the operator is typing in, or null
 * @param summary        on the review step: every form step with its fields, so the applicant can check everything
 *                       (in every language they chose) before the operator submits
 * @param confirming     the operator is authenticating to submit (the review stays on screen)
 */
public record ApplicantFormSnapshot(String registrationId, List<String> languages, Map<String, String> processLabel,
		List<Step> steps, int currentStep, List<FieldGroup> groups, String focusedFieldId, List<StepFields> summary,
		boolean confirming) {

	/** a form step and its visible fields */
	public record StepFields(Step step, List<FieldGroup> groups) {
	}

	public enum StepKind {
		FORM, PREVIEW
	}

	public enum StepState {
		DONE, CURRENT, UPCOMING, SKIPPED
	}

	/** a step of the form; label per language */
	public record Step(String id, StepKind kind, Map<String, String> label, StepState state) {
	}

	/** fields the form lays out together (one alignment group) */
	public record FieldGroup(String id, List<Field> fields) {
	}

	public enum FieldKind {
		/** text, dropdown, buttons, dates: values per language */
		VALUE,
		/** a yes / no checkbox */
		CHECK,
		/** a scanned document */
		DOCUMENT,
		/** a biometric capture */
		BIOMETRICS,
		/** an HTML text the applicant agrees to (consent) */
		HTML
	}

	/**
	 * One field.
	 *
	 * @param values   for VALUE: one entry per language that has a value (language may be null for values that are
	 *                 not language specific); for CHECK: "Y" / "N"; for DOCUMENT: the document type name per
	 *                 language; for HTML: the content per language
	 * @param detail   extra line: age for a date of birth, reference number for a document
	 * @param complete whether the field has a value / the document is scanned / all biometrics are done
	 */
	public record Field(String id, FieldKind kind, Map<String, String> label, boolean required, List<Value> values,
			String detail, boolean complete, List<BiometricGroup> biometrics, byte[] photo) {
	}

	/** a value in a language (language null when the value is the same in every language) */
	public record Value(String language, String text) {
	}

	public enum CaptureState {
		CAPTURED, EXCEPTION, PENDING
	}

	/** one modality of a biometric field (face, left hand, ...); label key is the modality name */
	public record BiometricGroup(String modality, List<BiometricItem> items) {
	}

	/** one body part of a modality */
	public record BiometricItem(String attribute, CaptureState state) {
	}
}
