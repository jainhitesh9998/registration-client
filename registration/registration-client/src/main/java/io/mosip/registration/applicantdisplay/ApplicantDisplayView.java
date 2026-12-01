package io.mosip.registration.applicantdisplay;

import static io.mosip.registration.applicantdisplay.ApplicantDisplayTexts.all;
import static io.mosip.registration.applicantdisplay.ApplicantDisplayTexts.isRightToLeft;
import static io.mosip.registration.applicantdisplay.ApplicantDisplayTexts.pick;
import static io.mosip.registration.applicantdisplay.ApplicantDisplayTexts.text;
import static io.mosip.registration.applicantdisplay.ApplicantDisplayTexts.texts;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.BiometricGroup;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.BiometricItem;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.CaptureState;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.Field;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.FieldGroup;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.Step;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.StepKind;
import io.mosip.registration.applicantdisplay.ApplicantFormSnapshot.Value;
import io.mosip.registration.controller.TemplateTheme;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.NodeOrientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.scene.web.WebView;
import javafx.util.Duration;

/**
 * Draws the applicant display: a welcome screen, the form being filled (steps, then the current step's fields
 * grouped like the form), the preview, a waiting screen during the operator's authentication, and a submitted
 * screen. Knows nothing about the form: everything comes from an {@link ApplicantFormSnapshot}. Read-only; the
 * window makes it non-interactive. JavaFX application thread only.
 */
class ApplicantDisplayView {

	private static final String LOGO = "/images/logo-final-small.png";
	private static final double FIELD_WIDTH = 380;
	private static final double HTML_HEIGHT = 360;
	/** check mark and an en space (a plain space after the mark collapses in Noto Sans) */
	private static final String CHECK = "\u2713\u2002";
	private static final String CROSS = "\u2715\u2002";
	private static final Duration CHANGE_HIGHLIGHT = Duration.seconds(2.5);

	private final BorderPane root = new BorderPane();
	private final ScrollPane formScroll = new ScrollPane();
	private final Map<String, WebView> webViews = new HashMap<>();
	private final Map<String, String> webContents = new HashMap<>();

	/** what each field showed last time, to highlight what just changed */
	private final Map<String, String> lastValues = new HashMap<>();
	private String lastRegistrationId;
	private String lastStepId;
	private String lastFocusedFieldId;
	private boolean lastConfirming;

	ApplicantDisplayView() {
		root.getStyleClass().add("applicantDisplay");
		formScroll.getStyleClass().add("adScroll");
		formScroll.setFitToWidth(true);
		formScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
	}

	BorderPane getRoot() {
		return root;
	}

	/** between registrations */
	void showWelcome(List<String> languages) {
		reset();
		VBox box = centered("adWelcome");
		box.getChildren().add(logo(72));
		box.getChildren().add(centeredStack(texts(languages, ApplicantDisplayTexts.WELCOME), "adHeroTitle", "adHeroTitleSecondary"));
		box.getChildren().add(centeredStack(texts(languages, ApplicantDisplayTexts.WELCOME_HINT), "adHeroHint", "adHeroHint"));
		setPage(null, null, box, null, languages);
	}

	/** after the packet was created */
	void showCompleted(List<String> languages, String registrationId) {
		reset();
		VBox box = centered("adCompleted");
		Label check = new Label("✓");
		check.getStyleClass().add("adHeroIcon");
		box.getChildren().add(check);
		box.getChildren().add(centeredStack(texts(languages, ApplicantDisplayTexts.COMPLETED_TITLE), "adHeroTitle", "adHeroTitleSecondary"));
		if (registrationId != null) {
			VBox id = new VBox(4);
			id.setAlignment(Pos.CENTER);
			id.getStyleClass().add("adIdBox");
			VBox caption = stack(texts(languages, ApplicantDisplayTexts.COMPLETED_ID), "adIdCaption", "adIdCaption");
			caption.setAlignment(Pos.CENTER);
			id.getChildren().add(caption);
			Label number = new Label(group(registrationId));
			number.getStyleClass().add("adIdNumber");
			number.setNodeOrientation(NodeOrientation.LEFT_TO_RIGHT);
			id.getChildren().add(number);
			box.getChildren().add(id);
		}
		box.getChildren().add(centeredStack(texts(languages, ApplicantDisplayTexts.COMPLETED_HINT), "adHeroHint", "adHeroHint"));
		setPage(null, null, box, null, languages);
	}

	/** the form being filled */
	void showForm(ApplicantFormSnapshot snapshot) {
		List<String> languages = snapshot.languages();
		if (!snapshot.registrationId().equals(lastRegistrationId)) {
			reset();
			lastRegistrationId = snapshot.registrationId();
		}
		Step current = snapshot.currentStep() >= 0 ? snapshot.steps().get(snapshot.currentStep()) : null;
		// back to the top for a new step, and when the operator starts confirming (the banner is at the top)
		boolean stepChanged = (current != null && !current.id().equals(lastStepId))
				|| snapshot.confirming() != lastConfirming;
		lastStepId = current == null ? null : current.id();
		lastConfirming = snapshot.confirming();

		Node header = header(snapshot);
		Node rail = stepRail(snapshot);
		Node body;
		Node footer = footer(texts(languages, ApplicantDisplayTexts.REVIEW_HINT));
		if (current != null && current.kind() != StepKind.FORM) {
			body = summaryPage(snapshot, snapshot.confirming(), stepChanged);
		} else {
			body = formPage(snapshot, current, stepChanged);
		}
		setPage(header, rail, body, footer, languages);
	}

	private void reset() {
		lastValues.clear();
		lastRegistrationId = null;
		lastStepId = null;
		lastFocusedFieldId = null;
		lastConfirming = false;
		webViews.clear();
		webContents.clear();
		formScroll.setContent(null);
	}

	private void setPage(Node header, Node rail, Node body, Node footer, List<String> languages) {
		root.setNodeOrientation(!languages.isEmpty() && isRightToLeft(languages.get(0))
				? NodeOrientation.RIGHT_TO_LEFT : NodeOrientation.LEFT_TO_RIGHT);
		root.setTop(header);
		root.setLeft(rail);
		root.setCenter(body);
		root.setBottom(footer);
	}

	// ---------------------------------------------------------------- chrome

	private Node header(ApplicantFormSnapshot snapshot) {
		HBox header = new HBox(16);
		header.getStyleClass().add("adHeader");
		header.setAlignment(Pos.CENTER_LEFT);
		header.getChildren().add(logo(40));
		header.getChildren().add(stack(all(snapshot.processLabel(), snapshot.languages()), "adProcessTitle",
				"adProcessTitleSecondary"));
		Region spacer = new Region();
		HBox.setHgrow(spacer, Priority.ALWAYS);
		header.getChildren().add(spacer);
		if (snapshot.currentStep() >= 0) {
			String language = snapshot.languages().get(0);
			Node progress = mixed(text(language, ApplicantDisplayTexts.STEP_PROGRESS,
					snapshot.currentStep() + 1, snapshot.steps().size()), "adStepProgressText");
			HBox pill = new HBox(progress);
			pill.setAlignment(Pos.CENTER);
			pill.getStyleClass().add("adStepProgress");
			header.getChildren().add(pill);
		}
		return header;
	}

	private Node stepRail(ApplicantFormSnapshot snapshot) {
		VBox rail = new VBox(4);
		rail.getStyleClass().add("adStepRail");
		List<Step> steps = snapshot.steps();
		for (int index = 0; index < steps.size(); index++) {
			Step step = steps.get(index);
			Label badge = new Label(switch (step.state()) {
				case DONE -> "✓";
				case SKIPPED -> "–";
				default -> String.valueOf(index + 1);
			});
			badge.getStyleClass().add("adStepBadge");
			badge.setMinWidth(Region.USE_PREF_SIZE);
			Label title = oriented(new Label(pick(step.label(), snapshot.languages())));
			title.setWrapText(true);
			title.getStyleClass().add("adStepTitle");
			HBox item = new HBox(12, badge, title);
			item.setAlignment(Pos.CENTER_LEFT);
			item.getStyleClass().addAll("adStep", switch (step.state()) {
				case DONE -> "adStepDone";
				case CURRENT -> "adStepCurrent";
				case SKIPPED -> "adStepSkipped";
				default -> "adStepUpcoming";
			});
			rail.getChildren().add(item);
		}
		return rail;
	}

	private Node footer(List<String> hints) {
		HBox footer = new HBox(12);
		footer.getStyleClass().add("adFooter");
		footer.setAlignment(Pos.CENTER_LEFT);
		Label icon = new Label("i");
		icon.getStyleClass().add("adFooterIcon");
		icon.setMinWidth(Region.USE_PREF_SIZE);
		footer.getChildren().addAll(icon, stack(hints, "adFooterText", "adFooterText"));
		return footer;
	}

	// ---------------------------------------------------------------- pages

	private Node formPage(ApplicantFormSnapshot snapshot, Step current, boolean stepChanged) {
		List<String> languages = snapshot.languages();
		VBox page = new VBox(20);
		page.getStyleClass().add("adPage");

		VBox titles = new VBox(4);
		if (current != null) {
			titles.getChildren().add(stack(all(current.label(), languages), "adPageTitle", "adPageTitleSecondary"));
		}
		titles.getChildren().add(stack(texts(languages, ApplicantDisplayTexts.REVIEW_TITLE), "adPageHint", "adPageHint"));
		page.getChildren().add(titles);

		VBox card = new VBox(24);
		card.getStyleClass().add("adCard");
		Node focusedNode = null;
		boolean firstLook = stepChanged || lastValues.isEmpty();
		for (FieldGroup group : snapshot.groups()) {
			FlowPane row = new FlowPane(20, 20);
			row.getStyleClass().add("adGroup");
			for (Field field : group.fields()) {
				boolean focused = field.id().equals(snapshot.focusedFieldId());
				Node tile = fieldTile(field, languages, focused, row);
				String signature = signature(field);
				String previous = lastValues.put(field.id(), signature);
				if (!firstLook && previous != null && !previous.equals(signature)) {
					highlight(tile);
				}
				if (focused) {
					focusedNode = tile;
				}
				row.getChildren().add(tile);
			}
			card.getChildren().add(row);
		}
		page.getChildren().add(card);

		double scroll = stepChanged ? 0 : formScroll.getVvalue();
		formScroll.setContent(page);
		formScroll.setVvalue(scroll);
		String focusedId = snapshot.focusedFieldId();
		if (focusedNode != null && !Objects.equals(focusedId, lastFocusedFieldId)) {
			Node target = focusedNode;
			Platform.runLater(() -> scrollIntoView(page, target));
		}
		lastFocusedFieldId = focusedId;
		return formScroll;
	}

	/**
	 * Everything entered, step by step, in every language the applicant chose: shown while the operator previews
	 * and authenticates, the last moment to ask for a correction.
	 */
	private Node summaryPage(ApplicantFormSnapshot snapshot, boolean authenticating, boolean stepChanged) {
		List<String> languages = snapshot.languages();
		VBox page = new VBox(20);
		page.getStyleClass().addAll("adPage", "adSummaryPage");
		if (authenticating) {
			HBox banner = new HBox(16);
			banner.setAlignment(Pos.CENTER_LEFT);
			banner.getStyleClass().add("adBanner");
			Label icon = new Label("\u2026");
			icon.getStyleClass().add("adBannerIcon");
			icon.setMinWidth(Region.USE_PREF_SIZE);
			VBox text = new VBox(2,
					stack(texts(languages, ApplicantDisplayTexts.AUTH_TITLE), "adBannerTitle", "adBannerTitle"),
					stack(texts(languages, ApplicantDisplayTexts.AUTH_HINT), "adBannerText", "adBannerText"));
			banner.getChildren().addAll(icon, text);
			page.getChildren().add(banner);
		}
		VBox titles = new VBox(4,
				stack(texts(languages, ApplicantDisplayTexts.PREVIEW_TITLE), "adPageTitle", "adPageTitleSecondary"),
				stack(texts(languages, ApplicantDisplayTexts.PREVIEW_HINT), "adPageHint", "adPageHint"));
		page.getChildren().add(titles);

		for (ApplicantFormSnapshot.StepFields step : snapshot.summary()) {
			VBox card = new VBox(20);
			card.getStyleClass().addAll("adCard", "adSummaryCard");
			card.getChildren().add(stack(all(step.step().label(), languages), "adSectionTitle", "adSectionTitleSecondary"));
			for (FieldGroup group : step.groups()) {
				FlowPane row = new FlowPane(20, 20);
				row.getStyleClass().add("adGroup");
				for (Field field : group.fields()) {
					row.getChildren().add(fieldTile(field, languages, false, row));
				}
				card.getChildren().add(row);
			}
			page.getChildren().add(card);
		}
		double scroll = stepChanged ? 0 : formScroll.getVvalue();
		formScroll.setContent(page);
		formScroll.setVvalue(scroll);
		lastFocusedFieldId = null;
		return formScroll;
	}

	// ---------------------------------------------------------------- fields

	private Node fieldTile(Field field, List<String> languages, boolean focused, FlowPane row) {
		VBox tile = new VBox(8);
		tile.getStyleClass().add("adField");
		if (focused) {
			tile.getStyleClass().add("adFieldFocused");
		}
		boolean wide = field.kind() == ApplicantFormSnapshot.FieldKind.BIOMETRICS
				|| field.kind() == ApplicantFormSnapshot.FieldKind.HTML;
		if (wide) {
			tile.prefWidthProperty().bind(row.widthProperty());
		} else {
			tile.setPrefWidth(FIELD_WIDTH);
			tile.setMinWidth(FIELD_WIDTH);
		}

		List<String> labels = all(field.label(), languages);
		boolean html = field.kind() == ApplicantFormSnapshot.FieldKind.HTML;
		HBox head = new HBox(8);
		head.setAlignment(Pos.CENTER_LEFT);
		// a text to read (consent) has no field name of its own and nothing to fill in
		if (!labels.isEmpty() || !html) {
			Label title = oriented(new Label((labels.isEmpty() ? field.id() : labels.get(0))
					+ (field.required() && !html ? " *" : "")));
			title.getStyleClass().add("adFieldLabel");
			title.setWrapText(true);
			head.getChildren().add(title);
		}
		if (focused) {
			Region spacer = new Region();
			HBox.setHgrow(spacer, Priority.ALWAYS);
			head.getChildren().addAll(spacer, chip(text(languages.get(0), ApplicantDisplayTexts.ENTERING), "adChipActive"));
		}
		if (!head.getChildren().isEmpty()) {
			tile.getChildren().add(head);
		}
		if (labels.size() > 1) {
			tile.getChildren().add(stack(labels.subList(1, labels.size()), "adFieldLabelSecondary", "adFieldLabelSecondary"));
		}

		switch (field.kind()) {
			case CHECK -> tile.getChildren().add(checkValue(field, languages));
			case DOCUMENT -> documentValue(tile, field, languages);
			case BIOMETRICS -> tile.getChildren().add(biometricsValue(field, languages));
			case HTML -> {
				for (Value content : field.values()) {
					WebView view = webView(field.id() + "|" + content.language(), content.text());
					view.setPrefHeight(HTML_HEIGHT);
					StackPane frame = new StackPane(view);
					frame.getStyleClass().add("adHtmlFrame");
					tile.getChildren().add(frame);
				}
			}
			default -> textValue(tile, field, languages);
		}
		return tile;
	}

	private void textValue(VBox tile, Field field, List<String> languages) {
		if (field.values().isEmpty()) {
			tile.getChildren().add(empty(languages, ApplicantDisplayTexts.NOT_ENTERED));
			return;
		}
		boolean tagged = field.values().size() > 1;
		for (Value value : field.values()) {
			Label text = new Label(value.text());
			text.getStyleClass().add("adValue");
			text.setWrapText(true);
			orient(text, value.language());
			HBox line = new HBox(10, text);
			line.setAlignment(Pos.BASELINE_LEFT);
			if (tagged && value.language() != null) {
				Label tag = new Label(ApplicantDisplayTexts.languageName(value.language()));
				orient(tag, value.language());
				tag.getStyleClass().add("adLangTag");
				tag.setMinWidth(Region.USE_PREF_SIZE);
				line.getChildren().add(tag);
			}
			tile.getChildren().add(line);
		}
		if (field.detail() != null) {
			tile.getChildren().add(mixed(text(languages.get(0), ApplicantDisplayTexts.AGE, field.detail()), "adDetail"));
		}
	}

	private Node checkValue(Field field, List<String> languages) {
		boolean yes = field.complete();
		Label mark = new Label(yes ? "✓" : "✕");
		mark.getStyleClass().addAll("adCheckMark", yes ? "adCheckYes" : "adCheckNo");
		mark.setMinWidth(Region.USE_PREF_SIZE);
		Label text = oriented(new Label(text(languages.get(0), yes ? ApplicantDisplayTexts.YES : ApplicantDisplayTexts.NO)));
		text.getStyleClass().add("adValue");
		HBox line = new HBox(10, mark, text);
		line.setAlignment(Pos.CENTER_LEFT);
		return line;
	}

	private void documentValue(VBox tile, Field field, List<String> languages) {
		String language = languages.get(0);
		if (field.values().isEmpty()) {
			tile.getChildren().add(empty(languages, ApplicantDisplayTexts.NOT_SCANNED));
			return;
		}
		Value name = field.values().get(0);
		Label type = new Label(name.text());
		type.getStyleClass().add("adValue");
		type.setWrapText(true);
		orient(type, name.language());
		tile.getChildren().add(type);
		if (field.detail() != null) {
			tile.getChildren().add(mixed(text(language, ApplicantDisplayTexts.REFERENCE, field.detail()), "adDetail"));
		}
		tile.getChildren().add(field.complete()
				? chip(CHECK + text(language, ApplicantDisplayTexts.SCANNED), "adChipSuccess")
				: chip(text(language, ApplicantDisplayTexts.NOT_SCANNED), "adChipPending"));
	}

	private Node biometricsValue(Field field, List<String> languages) {
		String language = languages.get(0);
		HBox box = new HBox(24);
		box.setAlignment(Pos.TOP_LEFT);
		if (field.photo() != null) {
			try {
				ImageView photo = new ImageView(new Image(new ByteArrayInputStream(field.photo())));
				photo.setPreserveRatio(true);
				photo.setFitHeight(180);
				photo.setFitWidth(150);
				Rectangle clip = new Rectangle(150, 180);
				clip.setArcWidth(16);
				clip.setArcHeight(16);
				photo.setClip(clip);
				StackPane frame = new StackPane(photo);
				frame.getStyleClass().add("adPhotoFrame");
				box.getChildren().add(frame);
			} catch (RuntimeException ignored) {
				// unreadable image: show the statuses only
			}
		}
		VBox rows = new VBox(12);
		HBox.setHgrow(rows, Priority.ALWAYS);
		for (BiometricGroup group : field.biometrics()) {
			boolean pending = group.items().stream().anyMatch(item -> item.state() == CaptureState.PENDING);
			Label name = oriented(new Label(text(language, ApplicantDisplayTexts.MODALITY + group.modality())));
			name.getStyleClass().add("adBioName");
			name.setMinWidth(160);
			name.setPrefWidth(160);
			// one chip per finger / eye: captured, could not be captured (exception) or still to do
			FlowPane parts = new FlowPane(8, 8);
			parts.setPrefWrapLength(720);
			HBox.setHgrow(parts, Priority.ALWAYS);
			if (group.items().size() == 1 && group.items().get(0).state() != CaptureState.EXCEPTION) {
				parts.getChildren().add(pending
						? chip(text(language, ApplicantDisplayTexts.NOT_CAPTURED), "adChipPending")
						: chip(CHECK + text(language, ApplicantDisplayTexts.CAPTURED), "adChipSuccess"));
			} else {
				for (BiometricItem item : group.items()) {
					String part = text(language, ApplicantDisplayTexts.PART + item.attribute());
					parts.getChildren().add(switch (item.state()) {
						case CAPTURED -> chip(CHECK + part, "adChipSuccess");
						case EXCEPTION -> chip(CROSS + part, "adChipWarning");
						default -> chip(part, "adChipPending");
					});
				}
			}
			HBox line = new HBox(16, name, parts);
			line.setAlignment(Pos.CENTER_LEFT);
			line.getStyleClass().add("adBioRow");
			rows.getChildren().add(line);
		}
		List<String> exceptions = new ArrayList<>();
		// named in full here ("Left Hand – Index Finger"): the chips above only say "Index Finger"
		field.biometrics().forEach(group -> group.items().stream()
				.filter(item -> item.state() == CaptureState.EXCEPTION)
				.forEach(item -> exceptions.add(text(language, ApplicantDisplayTexts.MODALITY + group.modality())
						+ " \u2013 " + text(language, ApplicantDisplayTexts.PART + item.attribute()))));
		if (!exceptions.isEmpty()) {
			Label note = oriented(new Label(text(language, ApplicantDisplayTexts.EXCEPTIONS, String.join(", ", exceptions))));
			note.getStyleClass().add("adBioException");
			note.setWrapText(true);
			rows.getChildren().add(note);
		}
		box.getChildren().add(rows);
		return box;
	}

	// ---------------------------------------------------------------- helpers

	private Node empty(List<String> languages, String key) {
		Label empty = oriented(new Label(text(languages.get(0), key)));
		empty.getStyleClass().add("adEmpty");
		return empty;
	}

	private static Label chip(String text, String styleClass) {
		Label chip = oriented(new Label(text));
		chip.getStyleClass().addAll("adChip", styleClass);
		chip.setMinWidth(Region.USE_PREF_SIZE);
		return chip;
	}

	/** primary text and, smaller, the same text in the other languages */
	private static VBox stack(List<String> lines, String primaryClass, String secondaryClass) {
		VBox box = new VBox(2);
		for (int index = 0; index < lines.size(); index++) {
			Label label = oriented(new Label(lines.get(index)));
			label.setWrapText(true);
			label.getStyleClass().add(index == 0 ? primaryClass : secondaryClass);
			if (index > 0) {
				label.getStyleClass().add("adSecondaryLanguage");
			}
			box.getChildren().add(label);
		}
		return box;
	}

	/**
	 * A text laid out in its own script's direction, whatever the screen's direction: an English line on an
	 * Arabic screen keeps its punctuation in place ("Tell the officer ... wrong.", "Full Name *").
	 */
	private static Label oriented(Label label) {
		String text = label.getText();
		if (text != null && !text.isEmpty()) {
			label.setNodeOrientation(hasRightToLeft(text) ? NodeOrientation.RIGHT_TO_LEFT : NodeOrientation.LEFT_TO_RIGHT);
		}
		return label;
	}

	/**
	 * Right-to-left text mixing words and numbers loses the spaces next to the numbers in JavaFX ("Step2 of5");
	 * one label per word, in a right-to-left row, reads correctly. Other text is a plain label.
	 */
	private static Node mixed(String text, String styleClass) {
		if (!hasRightToLeft(text) || !text.chars().anyMatch(Character::isDigit)) {
			Label label = oriented(new Label(text));
			label.getStyleClass().add(styleClass);
			return label;
		}
		HBox words = new HBox(5);
		words.setNodeOrientation(NodeOrientation.RIGHT_TO_LEFT);
		words.setAlignment(Pos.CENTER_LEFT);
		for (String word : text.trim().split("\\s+")) {
			Label label = new Label(word);
			label.getStyleClass().add(styleClass);
			label.setNodeOrientation(hasRightToLeft(word) ? NodeOrientation.RIGHT_TO_LEFT : NodeOrientation.LEFT_TO_RIGHT);
			words.getChildren().add(label);
		}
		return words;
	}

	private static boolean hasRightToLeft(String text) {
		return text.codePoints().anyMatch(c -> {
			Character.UnicodeBlock block = Character.UnicodeBlock.of(c);
			return block == Character.UnicodeBlock.ARABIC || block == Character.UnicodeBlock.HEBREW
					|| block == Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_A
					|| block == Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_B
					|| block == Character.UnicodeBlock.SYRIAC || block == Character.UnicodeBlock.THAANA;
		});
	}

	/** like stack, for the centred pages: every language's line centred under the first */
	private static VBox centeredStack(List<String> lines, String primaryClass, String secondaryClass) {
		VBox box = stack(lines, primaryClass, secondaryClass);
		box.setAlignment(Pos.CENTER);
		box.getChildren().forEach(line -> ((Label) line).setTextAlignment(javafx.scene.text.TextAlignment.CENTER));
		return box;
	}

	private static VBox centered(String styleClass) {
		VBox box = new VBox(20);
		box.setAlignment(Pos.CENTER);
		box.setFillWidth(false);
		box.getStyleClass().addAll("adCentered", styleClass);
		return box;
	}

	private static void orient(Label label, String language) {
		if (language != null) {
			label.setNodeOrientation(isRightToLeft(language) ? NodeOrientation.RIGHT_TO_LEFT : NodeOrientation.LEFT_TO_RIGHT);
		}
	}

	private Node logo(double height) {
		ImageView logo = new ImageView();
		try {
			logo.setImage(new Image(Objects.requireNonNull(getClass().getResourceAsStream(LOGO))));
		} catch (RuntimeException ignored) {
			// no logo resource
		}
		logo.setPreserveRatio(true);
		logo.setFitHeight(height);
		return logo;
	}

	/** one WebView per content key, reloaded only when its content changes */
	private WebView webView(String key, String content) {
		WebView view = webViews.computeIfAbsent(key, k -> {
			WebView created = new WebView();
			created.setContextMenuEnabled(false);
			created.setFocusTraversable(false);
			TemplateTheme.apply(created.getEngine());
			return created;
		});
		if (!Objects.equals(webContents.get(key), content)) {
			webContents.put(key, content);
			view.getEngine().loadContent(content);
		}
		return view;
	}

	private static void highlight(Node tile) {
		tile.getStyleClass().add("adFieldChanged");
		PauseTransition clear = new PauseTransition(CHANGE_HIGHLIGHT);
		clear.setOnFinished(event -> tile.getStyleClass().remove("adFieldChanged"));
		clear.play();
	}

	private void scrollIntoView(Node content, Node target) {
		if (formScroll.getContent() != content || target.getScene() == null) {
			return;
		}
		double contentHeight = content.getBoundsInLocal().getHeight();
		double viewport = formScroll.getViewportBounds().getHeight();
		if (contentHeight <= viewport) {
			return;
		}
		Bounds bounds = content.sceneToLocal(target.localToScene(target.getBoundsInLocal()));
		double top = formScroll.getVvalue() * (contentHeight - viewport);
		if (bounds.getMinY() >= top && bounds.getMaxY() <= top + viewport) {
			return;
		}
		double wanted = Math.max(0, bounds.getMinY() - 24);
		formScroll.setVvalue(Math.min(1, wanted / (contentHeight - viewport)));
	}

	/** what the applicant sees of a field, to notice changes */
	private static String signature(Field field) {
		StringBuilder builder = new StringBuilder().append(field.complete()).append('|').append(field.detail());
		field.values().forEach(value -> builder.append('|').append(value.language()).append('=')
				.append(field.kind() == ApplicantFormSnapshot.FieldKind.HTML ? value.text().length() : value.text()));
		field.biometrics().forEach(group -> group.items().forEach(item ->
				builder.append('|').append(item.attribute()).append(item.state())));
		if (field.photo() != null) {
			builder.append("|photo").append(Arrays.hashCode(field.photo()));
		}
		return builder.toString();
	}

	/** 29-digit registration ids read better in groups of five */
	private static String group(String id) {
		if (id.length() <= 10 || !id.chars().allMatch(Character::isDigit)) {
			return id;
		}
		StringBuilder builder = new StringBuilder();
		for (int index = 0; index < id.length(); index++) {
			if (index > 0 && index % 5 == 0) {
				builder.append(' ');
			}
			builder.append(id.charAt(index));
		}
		return builder.toString();
	}
}
