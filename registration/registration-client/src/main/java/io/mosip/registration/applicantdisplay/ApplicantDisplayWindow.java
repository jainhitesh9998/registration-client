package io.mosip.registration.applicantdisplay;

import java.util.List;

import io.mosip.kernel.core.logger.spi.Logger;
import io.mosip.registration.config.AppConfig;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.geometry.Rectangle2D;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.InputEvent;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.TouchEvent;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

/**
 * The window on the applicant's screen. It covers a screen other than the operator's (or the configured one), never
 * keeps the keyboard focus and ignores clicks, taps and keys; only scrolling works, so an applicant can read a long
 * page. It follows screens being connected or disconnected. With a single screen it shows nothing unless the
 * fallback window is configured (for testing). JavaFX application thread only.
 */
class ApplicantDisplayWindow {

	private static final Logger LOGGER = AppConfig.getLogger(ApplicantDisplayWindow.class);
	private static final String TITLE = "Applicant display";

	private final Stage owner;
	private final Parent content;
	private final List<String> stylesheets;
	private ApplicantDisplaySettings settings;
	private Stage stage;
	private Scene scene;
	private boolean windowed;
	private boolean watchingScreens;

	private final ListChangeListener<Screen> screensChanged = change -> Platform.runLater(this::place);
	private final ChangeListener<Boolean> focusTaken = (observable, wasFocused, focused) -> {
		if (Boolean.TRUE.equals(focused)) {
			returnFocus();
		}
	};

	ApplicantDisplayWindow(Stage owner, Parent content, List<String> stylesheets) {
		this.owner = owner;
		this.content = content;
		this.stylesheets = stylesheets;
	}

	/** shows the window where the settings say, or hides it when there is no screen for it */
	void open(ApplicantDisplaySettings settings) {
		this.settings = settings;
		if (!watchingScreens) {
			Screen.getScreens().addListener(screensChanged);
			watchingScreens = true;
		}
		place();
	}

	/** closes the window for good (feature switched off, application closing) */
	void close() {
		Screen.getScreens().removeListener(screensChanged);
		watchingScreens = false;
		if (stage != null) {
			stage.focusedProperty().removeListener(focusTaken);
			stage.close();
			stage.setScene(null);
			stage = null;
		}
	}

	boolean isShowing() {
		return stage != null && stage.isShowing();
	}

	private void place() {
		if (settings == null || owner == null) {
			return;
		}
		Screen screen = targetScreen();
		if (screen == null && !settings.isWindowFallback()) {
			hide();
			return;
		}
		boolean wantWindowed = screen == null;
		if (stage != null && wantWindowed != windowed) {
			// the stage style cannot change once shown
			stage.focusedProperty().removeListener(focusTaken);
			stage.close();
			stage.setScene(null);
			stage = null;
		}
		if (stage == null) {
			stage = createStage(wantWindowed);
			windowed = wantWindowed;
		}
		if (screen != null) {
			Rectangle2D bounds = screen.getBounds();
			stage.setX(bounds.getMinX());
			stage.setY(bounds.getMinY());
			stage.setWidth(bounds.getWidth());
			stage.setHeight(bounds.getHeight());
		} else if (!stage.isShowing()) {
			Rectangle2D area = Screen.getPrimary().getVisualBounds();
			stage.setWidth(Math.min(1280, area.getWidth()));
			stage.setHeight(Math.min(800, area.getHeight()));
			stage.setX(area.getMaxX() - stage.getWidth());
			stage.setY(area.getMinY());
		}
		if (!stage.isShowing()) {
			stage.show();
			LOGGER.info("Applicant display shown {}", windowed ? "as a window" : "on screen " + screen.getBounds());
			returnFocus();
		}
	}

	private void hide() {
		if (stage != null && stage.isShowing()) {
			stage.hide();
			LOGGER.info("Applicant display hidden: no screen for it");
		}
	}

	private Stage createStage(boolean asWindow) {
		Stage created = new Stage(asWindow ? StageStyle.DECORATED : StageStyle.UNDECORATED);
		created.initOwner(owner);
		created.setTitle(TITLE);
		created.setResizable(asWindow);
		if (scene == null) {
			scene = new Scene(content);
			scene.getStylesheets().setAll(stylesheets);
			blockInput(scene);
		}
		created.setScene(scene);
		created.focusedProperty().addListener(focusTaken);
		created.setOnCloseRequest(event -> {
			// only the configuration or the application closes it
			if (!asWindow) {
				event.consume();
			}
		});
		return created;
	}

	/** read only: no keys, clicks, taps or context menus; scrolling stays */
	private static void blockInput(Scene scene) {
		scene.addEventFilter(KeyEvent.ANY, InputEvent::consume);
		scene.addEventFilter(MouseEvent.MOUSE_PRESSED, InputEvent::consume);
		scene.addEventFilter(MouseEvent.MOUSE_RELEASED, InputEvent::consume);
		scene.addEventFilter(MouseEvent.MOUSE_CLICKED, InputEvent::consume);
		scene.addEventFilter(MouseEvent.DRAG_DETECTED, InputEvent::consume);
		scene.addEventFilter(TouchEvent.TOUCH_PRESSED, InputEvent::consume);
		scene.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, InputEvent::consume);
	}

	/** the operator keeps the keyboard */
	private void returnFocus() {
		Platform.runLater(() -> {
			if (owner.isShowing() && !owner.isFocused()) {
				owner.requestFocus();
			}
		});
	}

	/**
	 * The configured screen (1-based), or else the first screen that does not hold the operator's window.
	 */
	private Screen targetScreen() {
		List<Screen> screens = Screen.getScreens();
		if (settings.getScreenNumber() != null) {
			int index = settings.getScreenNumber() - 1;
			Screen configured = index < screens.size() ? screens.get(index) : null;
			return configured != null && !holdsOperator(configured) ? configured : null;
		}
		for (Screen screen : screens) {
			if (!holdsOperator(screen)) {
				return screen;
			}
		}
		return null;
	}

	private boolean holdsOperator(Screen screen) {
		Window window = owner;
		double centerX = window.getX() + window.getWidth() / 2;
		double centerY = window.getY() + window.getHeight() / 2;
		if (Double.isNaN(centerX) || Double.isNaN(centerY)) {
			return Screen.getPrimary().equals(screen);
		}
		return screen.getBounds().contains(centerX, centerY);
	}
}
