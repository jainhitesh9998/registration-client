package io.mosip.registration.applicantdisplay;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.apache.commons.io.IOUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import io.mosip.biometrics.util.ConvertRequestDto;
import io.mosip.biometrics.util.face.FaceDecoder;
import io.mosip.commons.packet.dto.packet.SimpleDto;
import io.mosip.kernel.core.logger.spi.Logger;
import io.mosip.kernel.core.templatemanager.spi.TemplateManagerBuilder;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.BiometricGroup;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.BiometricItem;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.CaptureState;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.Field;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.FieldGroup;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.FieldKind;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.Step;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.StepKind;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.StepFields;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.StepState;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.Value;
import io.mosip.registration.config.AppConfig;
import io.mosip.registration.constants.RegistrationConstants;
import io.mosip.registration.context.ApplicationContext;
import io.mosip.registration.context.SessionContext;
import io.mosip.registration.controller.GenericController;
import io.mosip.registration.dto.RegistrationDTO;
import io.mosip.registration.dto.packetmanager.BiometricsDto;
import io.mosip.registration.dto.packetmanager.DocumentDto;
import io.mosip.registration.dto.schema.ProcessSpecDto;
import io.mosip.registration.dto.schema.UiFieldDTO;
import io.mosip.registration.dto.schema.UiScreenDTO;
import io.mosip.registration.entity.DocumentType;
import io.mosip.registration.enums.Modality;
import io.mosip.registration.repositories.DocumentTypeRepository;
import io.mosip.registration.service.template.TemplateService;
import io.mosip.registration.util.control.FxControl;
import io.mosip.registration.validator.RequiredFieldValidator;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;

/**
 * Reads the registration form into an {@link ApplicantFormSnapshot}. This is the only class of the applicant display
 * that knows the form; it uses its public, read-only API (the process spec, the built field controls and their
 * visibility, the current step) and the registration data in the session. It never changes the form or the data.
 * <p>
 * The structure (steps, groups, field order, labels, languages) comes from the same process / UI spec the form is
 * built from, and a field is included only while it is visible on the operator's form, so the applicant sees the
 * form however the spec shapes it. Values are the ones recorded in the registration, i.e. what goes in the packet.
 * Must be called on the JavaFX application thread.
 */
@Component
public class ApplicantFormReader {

	private static final Logger LOGGER = AppConfig.getLogger(ApplicantFormReader.class);

	private static final String CONTROL_BIOMETRICS = "biometrics";
	private static final String CONTROL_DOCUMENT = "fileupload";
	private static final String CONTROL_CHECKBOX = "checkbox";
	private static final String CONTROL_HTML = "html";
	private static final String CONTROL_AGE_DATE = "ageDate";
	private static final String FACE_ISO_VERSION = "ISO19794_5_2011";
	private static final List<Modality> MODALITY_ORDER = List.of(Modality.FACE, Modality.FINGERPRINT_SLAB_LEFT,
			Modality.FINGERPRINT_SLAB_RIGHT, Modality.FINGERPRINT_SLAB_THUMBS, Modality.IRIS_DOUBLE);

	@Autowired
	private GenericController genericController;

	@Autowired
	private RequiredFieldValidator requiredFieldValidator;

	@Autowired
	private TemplateService templateService;

	@Autowired
	private TemplateManagerBuilder templateManagerBuilder;

	@Autowired
	private DocumentTypeRepository documentTypeRepository;

	/** per registration caches, dropped by {@link #forget()} */
	private String cachedRegistrationId;
	private ProcessSpecDto cachedProcessSpec;
	private final Map<String, String> htmlCache = new HashMap<>();
	private final Map<String, String> documentTypeNames = new HashMap<>();
	private byte[] photoSource;
	private byte[] photoImage;

	/** the registration in progress in the operator's session, or null */
	public RegistrationDTO currentRegistration() {
		Map<String, Object> session = SessionContext.map();
		Object registration = session == null ? null : session.get(RegistrationConstants.REGISTRATION_DATA);
		return registration instanceof RegistrationDTO ? (RegistrationDTO) registration : null;
	}

	public String currentRegistrationId() {
		RegistrationDTO registration = currentRegistration();
		return registration == null ? null : registration.getRegistrationId();
	}

	/**
	 * A cheap fingerprint of the recorded data, to notice changes made by paths that announce nothing.
	 */
	public int dataFingerprint() {
		RegistrationDTO registration = currentRegistration();
		if (registration == null) {
			return 0;
		}
		int hash = Objects.hash(registration.getRegistrationId(), String.valueOf(registration.getDemographics()),
				registration.getBiometrics().keySet(), registration.getBiometricExceptions().keySet());
		for (Map.Entry<String, DocumentDto> document : registration.getDocuments().entrySet()) {
			hash = 31 * hash + Objects.hash(document.getKey(), document.getValue().getType(),
					document.getValue().getRefNumber());
		}
		return hash;
	}

	/** drops what was cached for the previous registration */
	public void forget() {
		cachedRegistrationId = null;
		cachedProcessSpec = null;
		htmlCache.clear();
		documentTypeNames.clear();
		photoSource = null;
		photoImage = null;
	}

	/**
	 * Reads the form of the given registration. Returns null when that registration is no longer the one in the
	 * session or its form is not shown (the caller then shows nothing of it).
	 */
	public ApplicantFormSnapshot read(String registrationId, ApplicantDisplaySettings settings, Scene formScene) {
		RegistrationDTO registration = currentRegistration();
		if (registrationId == null || registration == null || !registrationId.equals(registration.getRegistrationId())) {
			return null;
		}
		if (!registrationId.equals(cachedRegistrationId)) {
			forget();
			cachedRegistrationId = registrationId;
		}
		Map<String, FxControl> controls = GenericController.getFxControlMap();
		ProcessSpecDto processSpec = processSpec(registration);
		if (processSpec == null || controls.isEmpty()) {
			return null;
		}

		List<String> languages = registration.getSelectedLanguagesByApplicant() == null
				? List.of(ApplicationContext.applicationLanguage())
				: List.copyOf(registration.getSelectedLanguagesByApplicant());
		String currentScreen = currentScreenName();

		List<UiScreenDTO> screens = new ArrayList<>(processSpec.getScreens());
		screens.sort(Comparator.comparingInt(UiScreenDTO::getOrder));

		boolean onPreview = "PREVIEW".equals(currentScreen);
		boolean onAuth = "AUTH".equals(currentScreen);
		boolean summarise = onPreview || onAuth;

		List<Step> steps = new ArrayList<>();
		List<FieldGroup> groups = List.of();
		List<StepFields> summary = new ArrayList<>();
		int currentIndex = -1;
		for (UiScreenDTO screen : screens) {
			List<UiFieldDTO> built = builtFields(screen, controls);
			if (built.isEmpty()) {
				// the form shows no step for a screen without fields
				continue;
			}
			boolean current = screen.getName().equals(currentScreen);
			if (current) {
				currentIndex = steps.size();
				groups = readGroups(built, controls, registration, languages, settings, false);
			}
			boolean anyVisible = built.stream().anyMatch(field -> isShown(field, controls, settings));
			Step step = new Step(screen.getName(), StepKind.FORM, label(screen.getLabel()),
					stepState(current, currentScreen, currentIndex, anyVisible));
			steps.add(step);
			if (summarise && anyVisible) {
				List<FieldGroup> stepGroups = readGroups(built, controls, registration, languages, settings, true);
				if (!stepGroups.isEmpty()) {
					summary.add(new StepFields(step, stepGroups));
				}
			}
		}
		// the operator's authentication is their sign-off, not a step of the applicant's: the review stays current
		if (summarise) {
			currentIndex = steps.size();
		}
		steps.add(new Step("PREVIEW", StepKind.PREVIEW, bundleLabels(languages, RegistrationConstants.previewHeader),
				stepState(summarise, currentScreen, currentIndex, true)));

		String focused = groups.isEmpty() ? null : focusedFieldId(formScene, controls);
		return new ApplicantFormSnapshot(registrationId, languages, label(processSpec.getLabel()), steps, currentIndex,
				groups, focused, List.copyOf(summary), onAuth);
	}

	/** steps are added in order, so a step met before the current one is done */
	private StepState stepState(boolean current, String currentScreen, int currentIndex, boolean anyVisible) {
		if (current) {
			return StepState.CURRENT;
		}
		if (!anyVisible) {
			return StepState.SKIPPED;
		}
		return currentScreen != null && currentIndex < 0 ? StepState.DONE : StepState.UPCOMING;
	}

	private ProcessSpecDto processSpec(RegistrationDTO registration) {
		if (cachedProcessSpec == null) {
			cachedProcessSpec = genericController.getProcessSpec(registration.getProcessId(),
					registration.getIdSchemaVersion());
		}
		return cachedProcessSpec;
	}

	private String currentScreenName() {
		try {
			return genericController.getCurrentScreenName();
		} catch (RuntimeException exception) {
			// the form is not on screen (yet)
			return null;
		}
	}

	/** the fields of a screen the form has built a control for, in spec order */
	private List<UiFieldDTO> builtFields(UiScreenDTO screen, Map<String, FxControl> controls) {
		List<UiFieldDTO> built = new ArrayList<>();
		if (screen.getFields() != null) {
			for (UiFieldDTO field : screen.getFields()) {
				if (field.isInputRequired() && controls.containsKey(field.getId())) {
					built.add(field);
				}
			}
		}
		return built;
	}

	private boolean isShown(UiFieldDTO field, Map<String, FxControl> controls, ApplicantDisplaySettings settings) {
		FxControl control = controls.get(field.getId());
		return control != null && control.getNode() != null && control.getNode().isVisible()
				&& !settings.getHiddenFields().contains(field.getId());
	}

	/**
	 * Groups exactly like the form: by alignment group, in spec order, visible fields only. A summary leaves out
	 * texts to read (consent), which hold no data of the applicant.
	 */
	private List<FieldGroup> readGroups(List<UiFieldDTO> fields, Map<String, FxControl> controls,
			RegistrationDTO registration, List<String> languages, ApplicantDisplaySettings settings, boolean summary) {
		Map<String, List<Field>> grouped = new LinkedHashMap<>();
		for (UiFieldDTO field : fields) {
			if (!isShown(field, controls, settings) || (summary && CONTROL_HTML.equals(field.getControlType()))) {
				continue;
			}
			String group = field.getAlignmentGroup() == null ? field.getId() + "TemplateGroup" : field.getAlignmentGroup();
			try {
				grouped.computeIfAbsent(group, key -> new ArrayList<>())
						.add(readField(field, controls.get(field.getId()), registration, languages, settings));
			} catch (RuntimeException exception) {
				LOGGER.error("Applicant display could not read field {}", field.getId(), exception);
			}
		}
		List<FieldGroup> groups = new ArrayList<>();
		grouped.forEach((id, groupFields) -> groups.add(new FieldGroup(id, List.copyOf(groupFields))));
		return groups;
	}

	private Field readField(UiFieldDTO field, FxControl control, RegistrationDTO registration, List<String> languages,
			ApplicantDisplaySettings settings) {
		boolean required = isRequired(field, registration);
		Map<String, String> label = label(field.getLabel());
		String controlType = field.getControlType() == null ? "" : field.getControlType();
		switch (controlType) {
			case CONTROL_BIOMETRICS:
				return readBiometrics(field, label, required, registration, settings);
			case CONTROL_DOCUMENT:
				return readDocument(field, label, required, registration, languages);
			case CONTROL_HTML:
				List<Value> content = new ArrayList<>();
				for (String language : languages) {
					String html = consentHtml(field, language, registration);
					if (html != null) {
						content.add(new Value(language, html));
					}
				}
				return new Field(field.getId(), FieldKind.HTML, label, required, content, null, true, List.of(), null);
			case CONTROL_CHECKBOX:
				Object checked = registration.getDemographics().get(field.getId());
				boolean yes = "Y".equalsIgnoreCase(String.valueOf(checked)) || "true".equalsIgnoreCase(String.valueOf(checked));
				return new Field(field.getId(), FieldKind.CHECK, label, required,
						List.of(new Value(null, yes ? "Y" : "N")), null, yes, List.of(), null);
			default:
				List<Value> values = values(registration.getDemographics().get(field.getId()), languages);
				String detail = null;
				if (CONTROL_AGE_DATE.equals(controlType) && !values.isEmpty()) {
					Object age = registration.AGE_GROUPS.get(field.getId() + "_age");
					detail = age == null ? null : String.valueOf(age);
				}
				return new Field(field.getId(), FieldKind.VALUE, label, required, values, detail, !values.isEmpty(),
						List.of(), null);
		}
	}

	private boolean isRequired(UiFieldDTO field, RegistrationDTO registration) {
		try {
			return requiredFieldValidator.isRequiredField(field, registration);
		} catch (Exception exception) {
			return field.isRequired();
		}
	}

	@SuppressWarnings("unchecked")
	private List<Value> values(Object data, List<String> languages) {
		List<Value> values = new ArrayList<>();
		if (data instanceof List) {
			List<SimpleDto> entries = new ArrayList<>();
			for (Object entry : (List<Object>) data) {
				if (entry instanceof SimpleDto) {
					entries.add((SimpleDto) entry);
				}
			}
			for (String language : languages) {
				entries.stream().filter(entry -> language.equals(entry.getLanguage())).findFirst()
						.filter(entry -> entry.getValue() != null && !entry.getValue().isBlank())
						.ifPresent(entry -> values.add(new Value(language, entry.getValue())));
			}
		} else if (data != null && !String.valueOf(data).isBlank()) {
			values.add(new Value(null, String.valueOf(data)));
		}
		return values;
	}

	private Field readDocument(UiFieldDTO field, Map<String, String> label, boolean required,
			RegistrationDTO registration, List<String> languages) {
		DocumentDto document = registration.getDocuments().get(field.getId());
		if (document == null) {
			return new Field(field.getId(), FieldKind.DOCUMENT, label, required, List.of(), null, false, List.of(), null);
		}
		List<Value> names = new ArrayList<>();
		for (String language : languages) {
			String name = documentTypeName(document.getType(), language);
			if (name != null && names.stream().noneMatch(value -> value.text().equals(name))) {
				names.add(new Value(language, name));
			}
		}
		if (names.isEmpty() && document.getType() != null) {
			names.add(new Value(null, document.getType()));
		}
		String reference = document.getRefNumber() == null || document.getRefNumber().isBlank() ? null
				: document.getRefNumber();
		return new Field(field.getId(), FieldKind.DOCUMENT, label, required, names, reference,
				document.getDocument() != null, List.of(), null);
	}

	private String documentTypeName(String code, String language) {
		if (code == null) {
			return null;
		}
		return documentTypeNames.computeIfAbsent(code + "|" + language, key -> {
			try {
				DocumentType type = documentTypeRepository.findByIsActiveTrueAndLangCodeAndCode(language, code);
				return type == null ? null : type.getName();
			} catch (RuntimeException exception) {
				return null;
			}
		});
	}

	private Field readBiometrics(UiFieldDTO field, Map<String, String> label, boolean required,
			RegistrationDTO registration, ApplicantDisplaySettings settings) {
		List<String> requiredAttributes;
		try {
			requiredAttributes = requiredFieldValidator.getRequiredBioAttributes(field, registration);
		} catch (Exception exception) {
			requiredAttributes = field.getBioAttributes();
		}
		List<String> attributes = field.getBioAttributes() == null ? List.of() : field.getBioAttributes();
		List<BiometricGroup> groups = new ArrayList<>();
		boolean complete = true;
		byte[] photo = null;
		for (Modality modality : MODALITY_ORDER) {
			List<BiometricItem> items = new ArrayList<>();
			for (String attribute : modality.getAttributes()) {
				if (!attributes.contains(attribute)) {
					continue;
				}
				boolean captured = !registration.getBiometric(field.getId(), List.of(attribute)).isEmpty();
				boolean exception = registration.isBiometricExceptionAvailable(field.getId(), attribute);
				boolean needed = requiredAttributes != null && requiredAttributes.contains(attribute);
				if (!captured && !exception && !needed) {
					continue;
				}
				CaptureState state = captured ? CaptureState.CAPTURED
						: exception ? CaptureState.EXCEPTION : CaptureState.PENDING;
				complete &= state != CaptureState.PENDING;
				items.add(new BiometricItem(attribute, state));
				if (modality == Modality.FACE && captured && settings.isPhotoEnabled()) {
					photo = facePhoto(registration.getBiometric(field.getId(), List.of(attribute)).get(0));
				}
			}
			if (!items.isEmpty()) {
				groups.add(new BiometricGroup(modality.name(), List.copyOf(items)));
			}
		}
		// like the form: with an exception marked, a photo proving it may be required (shown as a status only)
		if (field.isExceptionPhotoRequired() && registration.isBiometricExceptionAvailable(field.getId())) {
			boolean proof = !registration.getBiometric(field.getId(), Modality.EXCEPTION_PHOTO.getAttributes()).isEmpty();
			complete &= proof;
			groups.add(new BiometricGroup(Modality.EXCEPTION_PHOTO.name(), List.of(new BiometricItem(
					Modality.EXCEPTION_PHOTO.getAttributes().get(0), proof ? CaptureState.CAPTURED : CaptureState.PENDING))));
		}
		return new Field(field.getId(), FieldKind.BIOMETRICS, label, required, List.of(), null,
				complete && !groups.isEmpty(), List.copyOf(groups), photo);
	}

	/** the captured face as an image; decoded once per capture */
	private byte[] facePhoto(BiometricsDto face) {
		byte[] iso = face.getAttributeISO();
		if (iso == null) {
			return null;
		}
		if (iso != photoSource) {
			photoSource = iso;
			photoImage = null;
			try {
				ConvertRequestDto request = new ConvertRequestDto();
				request.setVersion(FACE_ISO_VERSION);
				request.setInputBytes(iso);
				photoImage = FaceDecoder.convertFaceISOToImageBytes(request);
			} catch (Exception exception) {
				LOGGER.error("Applicant display could not decode the face photo", exception);
			}
		}
		return photoImage;
	}

	/** consent text, rendered like the form renders it; once per registration and language */
	private String consentHtml(UiFieldDTO field, String language, RegistrationDTO registration) {
		return htmlCache.computeIfAbsent(field.getId() + "|" + language, key -> {
			try {
				String template = templateService.getHtmlTemplate(field.getTemplateName(), language);
				if (template == null) {
					return null;
				}
				InputStream merged = templateManagerBuilder.build().merge(
						new ByteArrayInputStream(template.getBytes(StandardCharsets.UTF_8)),
						registration.getMVELDataContext());
				StringWriter writer = new StringWriter();
				IOUtils.copy(merged, writer, StandardCharsets.UTF_8);
				return writer.toString();
			} catch (Exception exception) {
				LOGGER.error("Applicant display could not render {} in {}", field.getId(), language, exception);
				return null;
			}
		});
	}

	/** the field whose control holds the keyboard focus on the operator's form */
	private String focusedFieldId(Scene scene, Map<String, FxControl> controls) {
		if (scene == null || scene.getFocusOwner() == null) {
			return null;
		}
		Map<Node, String> roots = new IdentityHashMap<>();
		controls.forEach((id, control) -> {
			if (control.getNode() != null) {
				roots.put(control.getNode(), id);
			}
		});
		for (Node node = scene.getFocusOwner(); node != null; node = node.getParent()) {
			String id = roots.get(node);
			if (id != null) {
				return id;
			}
			if (node instanceof Parent && node.getParent() == null) {
				break;
			}
		}
		return null;
	}

	private Map<String, String> label(Map<String, String> labels) {
		return labels == null ? Map.of() : Collections.unmodifiableMap(new HashMap<>(labels));
	}

	private Map<String, String> bundleLabels(List<String> languages, String key) {
		Map<String, String> labels = new HashMap<>();
		for (String language : languages) {
			try {
				labels.put(language, ApplicationContext.getBundle(language, RegistrationConstants.LABELS).getString(key));
			} catch (RuntimeException exception) {
				// no bundle / key for this language
			}
		}
		return labels;
	}
}
