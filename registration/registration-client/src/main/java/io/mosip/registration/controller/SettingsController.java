package io.mosip.registration.controller;

import static io.mosip.registration.constants.LoggerConstants.LOG_REG_SCAN_CONTROLLER;
import static io.mosip.registration.constants.LoggerConstants.LOG_SELECT_LANGUAGE;
import static io.mosip.registration.constants.RegistrationConstants.APPLICATION_ID;
import static io.mosip.registration.constants.RegistrationConstants.APPLICATION_NAME;

import java.io.IOException;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;

import io.mosip.kernel.core.exception.ExceptionUtils;
import io.mosip.kernel.core.logger.spi.Logger;
import io.mosip.registration.config.AppConfig;
import io.mosip.registration.constants.RegistrationConstants;
import io.mosip.registration.constants.RegistrationUIConstants;
import io.mosip.registration.context.ApplicationContext;
import io.mosip.registration.controller.reg.HeaderController;
import io.mosip.registration.controller.settings.impl.DeviceSettingsController;
import io.mosip.registration.controller.settings.impl.GlobalConfigSettingsController;
import io.mosip.registration.controller.settings.impl.ScheduledJobsSettingsController;
import io.mosip.registration.dto.schema.SettingsSchema;
import io.mosip.registration.exception.RegBaseCheckedException;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.HPos;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.RowConstraints;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

@Controller
public class SettingsController extends BaseController {

	/**
	 * Instance of {@link Logger}
	 */
	private static final Logger LOGGER = AppConfig.getLogger(SettingsController.class);

	@FXML
	private GridPane parentGridPane;

	@Autowired
	private HeaderController headerController;

	@Autowired
	private ScheduledJobsSettingsController scheduledJobsSettingsController;

	@Autowired
	private GlobalConfigSettingsController globalConfigSettingsController;

	@Autowired
	private DeviceSettingsController deviceSettingsController;
	
	@Autowired
	private GenericController genericController;

	private Stage popupStage;

	public void init(List<SettingsSchema> settingsByRole) {
		try {
			LOGGER.info("Opening pop-up screen to show Settings Page");
			
			if (genericController.getKeyboardStage() != null && genericController.getKeyboardStage().isShowing()) {
				genericController.getKeyboardStage().close();
			}

			popupStage = new Stage();
			popupStage.initStyle(StageStyle.UNDECORATED);

			LOGGER.info(LOG_SELECT_LANGUAGE, APPLICATION_NAME, APPLICATION_ID, "loading Settings.fxml");
			Parent scanPopup = BaseController.load(getClass().getResource(RegistrationConstants.SETTINGS_PAGE));

			popupStage.setResizable(false);
			Scene scene = new Scene(scanPopup);
			scene.getStylesheets().add(ClassLoader.getSystemClassLoader().getResource(getCssName()).toExternalForm());

			setContent(settingsByRole);

			popupStage.setScene(scene);
			popupStage.initModality(Modality.WINDOW_MODAL);
			popupStage.initOwner(fXComponents.getStage());
			popupStage.show();

			LOGGER.info("Settings screen launched");
		} catch (IOException | RegBaseCheckedException | RuntimeException exception) {
			LOGGER.error(String.format("%s -> Exception while Opening pop-up screen to open Settings page  %s -> %s",
					RegistrationConstants.USER_REG_SCAN_EXP, exception.getMessage(),
					ExceptionUtils.getStackTrace(exception)));

			getStage().getScene().getRoot().setDisable(false);
			generateAlert(RegistrationConstants.ERROR,
					RegistrationUIConstants.getMessageLanguageSpecific("UNABLE_LOAD_SETTINGS_PAGE"));
		}
	}

	public void exitWindow() {
		LOGGER.info(LOG_REG_SCAN_CONTROLLER, APPLICATION_NAME, APPLICATION_ID,
				"Calling exit window to close the settings popup");

		popupStage.close();
		parentGridPane.getChildren().clear();
		getStage().getScene().getRoot().setDisable(false);

		LOGGER.info(LOG_REG_SCAN_CONTROLLER, APPLICATION_NAME, APPLICATION_ID, "Settings popup is closed");
	}

	private void setContent(List<SettingsSchema> settingsByRole) throws RegBaseCheckedException {
		if (settingsByRole != null && !settingsByRole.isEmpty()) {
			GridPane gridPane = createGridPane(settingsByRole.size());
			addContentToGridPane(gridPane, settingsByRole);
			parentGridPane.add(gridPane, 1, 1);
		}
	}

	/**
	 * One row per settings page, like the home screen's quick actions: icon tile, page name, an "add shortcut" pin
	 * for device settings, and a chevron. Clicking the row opens the page.
	 */
	private void addContentToGridPane(GridPane gridPane, List<SettingsSchema> settings) throws RegBaseCheckedException {
		int rowIndex = 0;
		for (SettingsSchema schema : settings) {
			GridPane row = new GridPane();
			row.setId(schema.getName());
			row.getStyleClass().addAll("homeTile", "listRow", "settingsRow");
			ColumnConstraints iconColumn = new ColumnConstraints(52);
			ColumnConstraints textColumn = new ColumnConstraints();
			textColumn.setHgrow(Priority.ALWAYS);
			ColumnConstraints actionColumn = new ColumnConstraints();
			actionColumn.setHalignment(HPos.RIGHT);
			ColumnConstraints chevronColumn = new ColumnConstraints(24);
			chevronColumn.setHalignment(HPos.RIGHT);
			row.getColumnConstraints().addAll(iconColumn, textColumn, actionColumn, chevronColumn);

			StackPane iconTile = new StackPane();
			iconTile.getStyleClass().add("rowIcon");
			iconTile.setId(schema.getName());
			ImageView imageView = new ImageView(getImage(schema.getIcon(), true));
			imageView.setFitWidth(22);
			imageView.setFitHeight(22);
			imageView.setPreserveRatio(true);
			tintIcon(imageView, ICON_TINT);
			iconTile.getChildren().add(imageView);
			row.add(iconTile, 0, 0);

			Label label = new Label(schema.getLabel().get(ApplicationContext.applicationLanguage()));
			label.getStyleClass().addAll("settingsLabel", "rowTitle", "operationalTitle");
			label.setWrapText(true);
			row.add(label, 1, 0);

			if (schema.getName().equalsIgnoreCase(RegistrationConstants.DEVICE_SETTINGS_NAME)) {
				Button shortCutButton = new Button();
				shortCutButton.getStyleClass().addAll("iconButton", "settingsShortcutButton");
				ImageView shortCutIcon = new ImageView(getImage(RegistrationConstants.SHORTCUT_ICON, true));
				shortCutIcon.setFitWidth(18);
				shortCutIcon.setFitHeight(18);
				tintIcon(shortCutIcon, ICON_TINT);
				shortCutButton.setGraphic(shortCutIcon);
				shortCutButton.setTooltip(new Tooltip(
						applicationContext.getApplicationLanguageLabelBundle().getString("addShortcut")));
				shortCutButton.setOnAction(event -> {
					event.consume();
					createShortCut(schema);
				});
				// the pin is its own action: keep its click from opening the page
				shortCutButton.addEventHandler(MouseEvent.MOUSE_CLICKED, MouseEvent::consume);
				row.add(shortCutButton, 2, 0);
			}

			Label chevron = new Label("\u203A");
			chevron.getStyleClass().add("rowChevron");
			row.add(chevron, 3, 0);

			row.setOnMouseClicked(event -> loadFXML(schema.getFxml(), label.getText()));
			changeNodeOrientation(row);

			gridPane.add(row, 0, rowIndex++);
		}
	}

	public void createShortCut(SettingsSchema schema) {
		String controllerName = schema.getFxml().replace(".fxml", "Controller");
		HBox shortCutHBox = getShortCut(controllerName, schema.getShortcutIcon());
		if (shortCutHBox != null) {
			shortCutHBox.setId(schema.getName());
			headerController.addShortCut(shortCutHBox);
		}
	}

	private HBox getShortCut(String controllerName, String shortcutIcon) {
		switch (controllerName) {
		case "ScheduledJobsSettingsController":
			return scheduledJobsSettingsController.getShortCut(shortcutIcon);
		case "GlobalConfigSettingsController":
			return globalConfigSettingsController.getShortCut(shortcutIcon);
		case "DeviceSettingsController":
			return deviceSettingsController.getShortCut(shortcutIcon);
		default:
			return null;
		}
	}

	private void loadFXML(String fxmlName, String headerLabel) {
		LOGGER.info("Loading {} screen started.", fxmlName);
		try {
			exitWindow();
			if (getRegistrationDTOFromSession() != null && !goToSettingsFromRegistration()) {
				return;
			}
			FXMLLoader fxmlLoader = BaseController
					.loadChild(getClass().getResource(RegistrationConstants.FXML_PATH.concat(fxmlName)));
			Parent root = fxmlLoader.load();
			setHeader(fxmlLoader.getController().getClass().getSimpleName(), headerLabel);
			getScene(root);
		} catch (IOException ioException) {
			LOGGER.error("Exception in loading settings", ioException);
		}
		LOGGER.info("Loading {} screen ended.", fxmlName);
	}

	private void setHeader(String className, String headerLabel) {
		switch (className) {
		case "ScheduledJobsSettingsController":
			scheduledJobsSettingsController.setHeaderLabel(headerLabel);
			break;
		case "GlobalConfigSettingsController":
			globalConfigSettingsController.setHeaderLabel(headerLabel);
			break;
		case "DeviceSettingsController":
			deviceSettingsController.setHeaderLabel(headerLabel);
			break;
		}
	}

	private GridPane createGridPane(int size) {
		GridPane gridPane = new GridPane();
		gridPane.setVgap(8);
		ColumnConstraints columnConstraint = new ColumnConstraints();
		columnConstraint.setHgrow(Priority.ALWAYS);
		columnConstraint.setFillWidth(true);
		gridPane.getColumnConstraints().add(columnConstraint);
		return gridPane;
	}

}
