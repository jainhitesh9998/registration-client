package io.mosip.registration.applicantdisplay;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import io.mosip.kernel.core.logger.spi.Logger;
import io.mosip.registration.config.AppConfig;
import io.mosip.registration.context.ApplicationContext;
import io.mosip.registration.controller.FXComponents;
import io.mosip.registration.controller.GenericController;
import io.mosip.registration.event.RegistrationFormEvent;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.util.Duration;

/**
 * Second-screen view for the applicant: shows the registration form as the operator fills it, so the applicant can
 * check their details. Switched on by {@code mosip.registration.applicant.display.enabled} (see
 * {@link ApplicantDisplaySettings}); when off, nothing is created and form events are ignored.
 * <p>
 * Coupling: the form only publishes {@link RegistrationFormEvent}s and knows nothing of this package. The form is
 * read by {@link ApplicantFormReader}, drawn by {@link ApplicantDisplayView} and shown by
 * {@link ApplicantDisplayWindow}. Deleting this package leaves the form working unchanged.
 * <p>
 * Privacy: only one registration is ever shown, and only while it is the one in the operator's session. A
 * watchdog checks that every second, so the screen falls back to the welcome page even if a closing event is
 * missed (cancel, home, logout, session timeout). Nothing of the operator's own screens (authentication, other
 * applicants' records) is mirrored: the view is drawn from the registration's own data.
 */
@Component
public class ApplicantDisplayService {

	private static final Logger LOGGER = AppConfig.getLogger(ApplicantDisplayService.class);
	private static final String STYLESHEET = "/applicant-display.css";

	private enum Phase {
		WELCOME, FORM, COMPLETED
	}

	@Autowired
	private ApplicantFormReader reader;

	@Autowired
	private FXComponents fxComponents;

	@Autowired
	private GenericController genericController;

	private ApplicantDisplaySettings settings;
	private ApplicantDisplayView view;
	private ApplicantDisplayWindow window;
	private Phase phase = Phase.WELCOME;
	private String registrationId;
	/** id shown on the "submitted" page */
	private String completedId;
	private List<String> applicantLanguages = List.of();
	private int lastFingerprint;

	private PauseTransition refreshDelay;
	private PauseTransition completedDelay;
	private Timeline watchdog;
	private Timeline startup;
	private Scene watchedScene;
	private final ChangeListener<Node> focusChanged = (observable, oldNode, newNode) -> scheduleRefresh();

	/**
	 * Shows the welcome page as soon as the operator's window is up (login screen), so the applicant's screen is
	 * never left showing the desktop. Waits up to two minutes for the window.
	 */
	@EventListener
	public void onApplicationStarted(ContextRefreshedEvent event) {
		try {
			Platform.runLater(() -> {
				if (startup != null) {
					return;
				}
				startup = new Timeline(new KeyFrame(Duration.seconds(1), tick -> {
					Stage operator = fxComponents.getStage();
					if (operator == null || !operator.isShowing()) {
						return;
					}
					startup.stop();
					handleSafely(null);
				}));
				startup.setCycleCount(120);
				startup.play();
			});
		} catch (IllegalStateException exception) {
			// no JavaFX toolkit (tests, tools): nothing to show
		}
	}

	@EventListener
	public void onFormEvent(RegistrationFormEvent event) {
		if (Platform.isFxApplicationThread()) {
			handleSafely(event);
		} else {
			Platform.runLater(() -> handleSafely(event));
		}
	}

	private void handleSafely(RegistrationFormEvent event) {
		try {
			handle(event);
		} catch (Throwable throwable) {
			// never let the second screen disturb the registration
			LOGGER.error("Applicant display failed on {}", event, throwable);
		}
	}

	/** event null: application started */
	private void handle(RegistrationFormEvent event) {
		settings = ApplicantDisplaySettings.load();
		if (!settings.isEnabled()) {
			shutDown();
			return;
		}
		if (event == null) {
			open();
			return;
		}
		switch (event.getType()) {
			case OPENED:
				registrationId = event.getRegistrationId();
				phase = Phase.FORM;
				reader.forget();
				open();
				watchFocus();
				refresh();
				break;
			case STEP_CHANGED:
				if (isCurrent(event)) {
					scheduleRefresh();
				}
				break;
			case DATA_CHANGED:
				if (isCurrent(event)) {
					scheduleRefresh();
				}
				break;
			case COMPLETED:
				if (phase == Phase.FORM && Objects.equals(registrationId, event.getRegistrationId())) {
					showCompleted();
				}
				break;
			case CLOSED:
				// a completed registration keeps its "submitted" page (no personal data) until its timer ends
				if (phase == Phase.FORM && (event.getRegistrationId() == null
						|| event.getRegistrationId().equals(registrationId))) {
					showWelcome();
				}
				break;
			default:
				break;
		}
	}

	private boolean isCurrent(RegistrationFormEvent event) {
		return phase == Phase.FORM && registrationId != null && registrationId.equals(event.getRegistrationId());
	}

	private void open() {
		if (window == null) {
			view = new ApplicantDisplayView();
			window = new ApplicantDisplayWindow(fxComponents.getStage(), view.getRoot(), stylesheets());
			view.showWelcome(welcomeLanguages());
			watchdog = new Timeline(new KeyFrame(Duration.seconds(1), event -> checkSession()));
			watchdog.setCycleCount(Animation.INDEFINITE);
			watchdog.play();
		}
		window.open(settings);
	}

	private void shutDown() {
		if (window == null) {
			return;
		}
		unwatchFocus();
		stop(refreshDelay);
		stop(completedDelay);
		if (watchdog != null) {
			watchdog.stop();
			watchdog = null;
		}
		window.close();
		window = null;
		view = null;
		phase = Phase.WELCOME;
		registrationId = null;
		reader.forget();
		LOGGER.info("Applicant display switched off");
	}

	private void scheduleRefresh() {
		if (window == null) {
			return;
		}
		if (refreshDelay == null) {
			refreshDelay = new PauseTransition(Duration.millis(150));
			refreshDelay.setOnFinished(event -> {
				try {
					refresh();
				} catch (Throwable throwable) {
					LOGGER.error("Applicant display refresh failed", throwable);
				}
			});
		}
		refreshDelay.playFromStart();
	}

	private void refresh() {
		if (window == null || phase != Phase.FORM) {
			return;
		}
		if (!Objects.equals(registrationId, reader.currentRegistrationId())) {
			showWelcome();
			return;
		}
		if (!window.isShowing()) {
			// closed or hidden from outside (or its screen came back): show it again where it belongs
			window.open(settings);
		}
		ApplicantFormSnapshot snapshot = reader.read(registrationId, settings, watchedScene);
		lastFingerprint = reader.dataFingerprint();
		if (snapshot != null) {
			applicantLanguages = snapshot.languages();
			view.showForm(snapshot);
		}
	}

	/** every second: the registration on screen must still be the operator's; pick up unannounced changes */
	private void checkSession() {
		try {
			if (phase == Phase.COMPLETED) {
				// the next applicant must not see the previous one's application id
				String current = reader.currentRegistrationId();
				if (current != null && !current.equals(completedId)) {
					showWelcome();
				}
				return;
			}
			if (phase != Phase.FORM) {
				return;
			}
			if (!Objects.equals(registrationId, reader.currentRegistrationId())) {
				showWelcome();
			} else if (reader.dataFingerprint() != lastFingerprint) {
				scheduleRefresh();
			}
		} catch (Throwable throwable) {
			LOGGER.error("Applicant display check failed", throwable);
			showWelcome();
		}
	}

	private void showWelcome() {
		phase = Phase.WELCOME;
		registrationId = null;
		completedId = null;
		applicantLanguages = List.of();
		unwatchFocus();
		stop(refreshDelay);
		stop(completedDelay);
		reader.forget();
		if (view != null) {
			view.showWelcome(welcomeLanguages());
		}
	}

	private void showCompleted() {
		completedId = registrationId;
		phase = Phase.COMPLETED;
		registrationId = null;
		unwatchFocus();
		stop(refreshDelay);
		reader.forget();
		view.showCompleted(applicantLanguages.isEmpty() ? welcomeLanguages() : applicantLanguages, completedId);
		completedDelay = new PauseTransition(Duration.seconds(settings.getCompletedSeconds()));
		completedDelay.setOnFinished(event -> {
			if (phase == Phase.COMPLETED) {
				showWelcome();
			}
		});
		completedDelay.play();
	}

	/** follows the operator's keyboard focus to point at the field being typed */
	private void watchFocus() {
		Scene scene = fxComponents.getScene();
		if (scene == watchedScene) {
			return;
		}
		unwatchFocus();
		watchedScene = scene;
		if (scene != null) {
			scene.focusOwnerProperty().addListener(focusChanged);
		}
	}

	private void unwatchFocus() {
		if (watchedScene != null) {
			watchedScene.focusOwnerProperty().removeListener(focusChanged);
			watchedScene = null;
		}
	}

	private List<String> welcomeLanguages() {
		List<String> languages = new ArrayList<>();
		try {
			languages.add(ApplicationContext.applicationLanguage());
			for (String language : ApplicationContext.getInstance().getMandatoryLanguages()) {
				if (!languages.contains(language)) {
					languages.add(language);
				}
			}
		} catch (RuntimeException exception) {
			// configuration not loaded
		}
		if (languages.isEmpty()) {
			languages.add("eng");
		}
		return languages;
	}

	private List<String> stylesheets() {
		List<String> sheets = new ArrayList<>();
		URL theme = ClassLoader.getSystemClassLoader().getResource(genericController.getCssName());
		if (theme != null) {
			sheets.add(theme.toExternalForm());
		}
		URL own = getClass().getResource(STYLESHEET);
		if (own != null) {
			sheets.add(own.toExternalForm());
		}
		return sheets;
	}

	private static void stop(Animation animation) {
		if (animation != null) {
			animation.stop();
		}
	}
}
