package io.mosip.registration.controller.settings.impl;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;

import io.mosip.kernel.core.exception.ExceptionUtils;
import io.mosip.kernel.core.logger.spi.Logger;
import io.mosip.registration.config.AppConfig;
import io.mosip.registration.constants.RegistrationConstants;
import io.mosip.registration.constants.RegistrationUIConstants;
import io.mosip.registration.context.ApplicationContext;
import io.mosip.registration.context.SessionContext;
import io.mosip.registration.controller.BaseController;
import io.mosip.registration.controller.RestartController;
import io.mosip.registration.controller.settings.SettingsInterface;
import io.mosip.registration.dto.ResponseDTO;
import io.mosip.registration.entity.SyncControl;
import io.mosip.registration.entity.SyncJobDef;
import io.mosip.registration.exception.RegBaseCheckedException;
import io.mosip.registration.service.config.JobConfigurationService;
import io.mosip.registration.service.config.LocalConfigService;
import javafx.application.Platform;
import javafx.concurrent.Service;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.Node;
import javafx.geometry.HPos;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.RowConstraints;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;

@Controller
public class ScheduledJobsSettingsController extends BaseController implements SettingsInterface {

	/**
	 * Instance of {@link Logger}
	 */
	private static final Logger LOGGER = AppConfig.getLogger(ScheduledJobsSettingsController.class);

	@FXML
	private ScrollPane contentPane;

	@FXML
	private Label headerLabel;

	@FXML
	private GridPane header;

	@FXML
	private StackPane progressIndicatorPane;

	@FXML
	private ProgressIndicator progressIndicator;

	@Autowired
	private JobConfigurationService jobConfigurationService;

	@Autowired
	private LocalConfigService localConfigService;

	@Autowired
	private RestartController restartController;
	
	private List<String> offlineUntaggedJobs = new ArrayList<>();

	@Override
	public void setHeaderLabel(String headerLabel) {
		LOGGER.info("Setting header label as {}", headerLabel);

		this.headerLabel.setText(headerLabel);
		setContent();
	}

	@Override
	public HBox getShortCut(String shortcutIcon) {
		try {
			HBox shortCutHbox = new HBox();
			shortCutHbox.setAlignment(Pos.CENTER);
			ImageView imageView = new ImageView(getImage(shortcutIcon, true));
			imageView.setFitHeight(24);
			imageView.setFitWidth(24);
			shortCutHbox.getChildren().add(imageView);
			return shortCutHbox;
		} catch (RegBaseCheckedException e) {
			LOGGER.error("Exception while getting image");
		}
		return null;
	}

	private void setContent() {
		try {
			SessionContext.map().put(RegistrationConstants.ISPAGE_NAVIGATION_ALERT_REQ,
					RegistrationConstants.ENABLE);
			
			offlineUntaggedJobs.clear();
			if (jobConfigurationService.getOfflineJobs() != null && !jobConfigurationService.getOfflineJobs().isEmpty()) {
				offlineUntaggedJobs.addAll(jobConfigurationService.getOfflineJobs());
			}
			if (jobConfigurationService.getUnTaggedJobs() != null && !jobConfigurationService.getUnTaggedJobs().isEmpty()) {
				offlineUntaggedJobs.addAll(jobConfigurationService.getUnTaggedJobs());
			}
			
			List<SyncJobDef> syncJobs = jobConfigurationService.getSyncJobs();
			GridPane gridPane = createGridPane(syncJobs.size());
			addContentToGridPane(gridPane, syncJobs);
			contentPane.setContent(gridPane);
		} catch (RegBaseCheckedException exception) {
			LOGGER.error(String.format("%s -> Exception while Opening Settings page  %s -> %s",
					RegistrationConstants.USER_REG_SCAN_EXP, exception.getMessage(),
					ExceptionUtils.getStackTrace(exception)));

			generateAlert(RegistrationConstants.ERROR,
					RegistrationUIConstants.getMessageLanguageSpecific("UNABLE_LOAD_SETTINGS_PAGE"));
		}
	}

	/**
	 * One row per job: name (with a running indicator), next and last run, the cron expression (editable with Save
	 * for permitted jobs) and a Run now button (hidden for offline / untagged jobs, as before).
	 */
	private void addContentToGridPane(GridPane gridPane, List<SyncJobDef> syncJobs) throws RegBaseCheckedException {
		List<String> permittedJobs = localConfigService.getPermittedJobs(RegistrationConstants.PERMITTED_JOB_TYPE);
		ResourceBundle labels = applicationContext.getApplicationLanguageLabelBundle();
		int rowIndex = 0;
		// column header: the cron caption once, above the cron fields
		GridPane headerRow = createJobRowGrid();
		headerRow.getStyleClass().add("jobListHeader");
		Label cronHeader = new Label(labels.getString(RegistrationConstants.CRON_EXPRESSION_LABEL).replace(":", "").trim());
		cronHeader.getStyleClass().add(RegistrationConstants.SYNC_JOB_LABEL_STYLE);
		headerRow.add(new Label(), 0, 0);
		headerRow.add(cronHeader, 1, 0);
		changeNodeOrientation(headerRow);
		gridPane.add(headerRow, 0, rowIndex++);
		for (SyncJobDef syncJob : syncJobs) {
			SyncControl syncControl = jobConfigurationService.getSyncControlOfJob(syncJob.getId());
			String localSyncFrequency = localConfigService.getValue(syncJob.getId());

			GridPane mainGridPane = createJobRowGrid();
			mainGridPane.setId(syncJob.getName());
			mainGridPane.getStyleClass().addAll(RegistrationConstants.SYNC_JOB_STYLE, "jobRow");

			// name + running indicator
			Label jobNameLabel = new Label(syncJob.getName());
			jobNameLabel.getStyleClass().addAll(RegistrationConstants.OPERATIONAL_TITLE, "jobName");
			jobNameLabel.setWrapText(true);
			ImageView runningImage = new ImageView();
			runningImage.setFitWidth(18);
			runningImage.setFitHeight(18);
			HBox labelHBox = new HBox(8, jobNameLabel, runningImage);
			labelHBox.setAlignment(Pos.CENTER_LEFT);

			String nextSyncTime = RegistrationConstants.HYPHEN;
			if (syncJob.getSyncFreq() != null) {
				nextSyncTime = getLocalZoneTime(jobConfigurationService.getNextRestartTime(
						localSyncFrequency != null && !localSyncFrequency.isBlank() ? localSyncFrequency
								: syncJob.getSyncFreq()));
			}
			Label nextRunLabel = new Label(labels.getString(RegistrationConstants.NEXT_RUN_LABEL) + nextSyncTime);
			nextRunLabel.getStyleClass().addAll(RegistrationConstants.OPERATIONAL_DETAILS, "jobMeta");

			String lastSyncTime = RegistrationConstants.HYPHEN;
			if (syncControl != null && syncControl.getLastSyncDtimes() != null) {
				lastSyncTime = getLocalZoneTime(syncControl.getLastSyncDtimes().toString());
			}
			Label lastRunLabel = new Label(labels.getString(RegistrationConstants.LAST_RUN_LABEL) + lastSyncTime);
			lastRunLabel.getStyleClass().addAll(RegistrationConstants.OPERATIONAL_DETAILS, "jobMeta");

			FlowPane metaPane = new FlowPane(20, 2, nextRunLabel, lastRunLabel);
			VBox jobVbox = new VBox(4, labelHBox, metaPane);
			jobVbox.setAlignment(Pos.CENTER_LEFT);
			mainGridPane.add(jobVbox, 0, 0);

			// cron expression (+ Save for permitted jobs)
			TextField cronTextField = new TextField();
			String cronExp = localConfigService.getValue(syncJob.getId());
			if (cronExp != null && !cronExp.isBlank()) {
				cronTextField.setText(cronExp);
			} else {
				cronTextField.setText(syncJob.getSyncFreq());
			}
			cronTextField.getStyleClass().add(RegistrationConstants.SYNC_JOB_TEXTFIELD_STYLE);
			Button submit = new Button(labels.getString(RegistrationConstants.SUBMIT_LABEL));
			submit.getStyleClass().add(RegistrationConstants.SYNC_JOB_BUTTON_STYLE);
			submit.managedProperty().bind(submit.visibleProperty());
			submit.setOnAction(event -> {
				modifyCronExpression(syncJob, cronTextField.getText());
			});

			cronTextField.focusedProperty().addListener((o, oldValue, newValue) -> {
				if (newValue) {
					Platform.runLater(() -> {
						int carretPosition = cronTextField.getCaretPosition();
						if (cronTextField.getAnchor() != carretPosition) {
							cronTextField.selectRange(carretPosition, carretPosition);
						}
					});
				}
			});

			if (!permittedJobs.contains(syncJob.getId())) {
				submit.setVisible(false);
				cronTextField.setEditable(false);
				cronTextField.getStyleClass().add("readOnly");
			}

			HBox cronInput = new HBox(8, cronTextField, submit);
			cronInput.setAlignment(Pos.CENTER_LEFT);
			mainGridPane.add(cronInput, 1, 0);

			// run now
			Button runNow = new Button(labels.getString(RegistrationConstants.RUN_NOW_LABEL));
			runNow.getStyleClass().addAll("backButton", "jobRunButton");
			ImageView syncIcon = new ImageView(getImage(RegistrationConstants.SYNC_IMG, true));
			syncIcon.setFitWidth(16);
			syncIcon.setFitHeight(16);
			tintIcon(syncIcon, ICON_TINT);
			runNow.setGraphic(syncIcon);
			if (offlineUntaggedJobs.contains(syncJob.getId())) {
				runNow.setVisible(false);
			}
			runNow.setOnAction(event -> executeJob(syncJob, runNow, runningImage));
			mainGridPane.add(runNow, 2, 0);

			changeNodeOrientation(mainGridPane);

			gridPane.add(mainGridPane, 0, rowIndex++);
		}
	}

	private void executeJob(SyncJobDef syncJob, Node imageVbox, ImageView runningImage) {
		ResourceBundle resourceBundle = ApplicationContext.getBundle(ApplicationContext.applicationLanguage(),
				RegistrationConstants.MESSAGES);
		
		if (!RegistrationConstants.PACKET_JOBS.contains(syncJob.getId())) {
			progressIndicatorPane.setVisible(true);
			getStage().getScene().getRoot().setDisable(true);
		}

		imageVbox.setDisable(true);
		Service<ResponseDTO> taskService = new Service<ResponseDTO>() {
			@Override
			protected Task<ResponseDTO> createTask() {
				return new Task<ResponseDTO>() {
					/*
					 * (non-Javadoc)
					 *
					 * @see javafx.concurrent.Task#call()
					 */
					@Override
					protected ResponseDTO call() {
						LOGGER.info("Started execution of job {}", syncJob.getName());

						Platform.runLater(() -> {
							try {
								runningImage.setImage(getImage("in-progress.png", true));
							} catch (RegBaseCheckedException e) {
								LOGGER.error("Error in getting imageview: " + e);
							}
						});
						return jobConfigurationService.executeJob(syncJob.getId(),
								RegistrationConstants.JOB_TRIGGER_POINT_USER);
					}
				};
			}
		};

		progressIndicator.progressProperty().bind(taskService.progressProperty());
		taskService.start();

		taskService.setOnSucceeded(event -> {
			getStage().getScene().getRoot().setDisable(false);
			progressIndicatorPane.setVisible(false);
			imageVbox.setDisable(false);
			runningImage.setImage(null);

			ResponseDTO responseDTO = taskService.getValue();

			if (responseDTO.getSuccessResponseDTO() != null) {
				LOGGER.info("Execution is successful for the job {}", syncJob.getName());

				if (!RegistrationConstants.PACKET_JOBS.contains(syncJob.getId())) {
					generateAlertLanguageSpecific(RegistrationConstants.ALERT_INFORMATION, MessageFormat
							.format(resourceBundle.getString("JOB_EXECUTION_SUCCESS_MSG"), syncJob.getName()));
				}
				
				if (responseDTO.getSuccessResponseDTO().getOtherAttributes() != null) {
					if (responseDTO.getSuccessResponseDTO().getOtherAttributes().containsKey(RegistrationConstants.RESTART) && configUpdateAlert("RESTART_MSG")) {
						restartController.restart();
					}
					if (responseDTO.getSuccessResponseDTO().getOtherAttributes().containsKey(RegistrationConstants.ROLES_MODIFIED)) {
						showAlertAndLogout();
					}
				}
			} else if (responseDTO.getErrorResponseDTOs() != null) {
				LOGGER.error("Job execution failed with response: " + responseDTO.getErrorResponseDTOs().get(0));

				generateAlertLanguageSpecific(RegistrationConstants.ALERT_INFORMATION,
						MessageFormat.format(resourceBundle.getString("JOB_EXECUTION_FAILURE_MSG"), syncJob.getName()));
			}
			setContent();
		});
		taskService.setOnFailed(event -> {
			LOGGER.error("Failed execution of the task: ", syncJob.getName());

			getStage().getScene().getRoot().setDisable(false);
			progressIndicatorPane.setVisible(false);
			imageVbox.setDisable(false);
			runningImage.setImage(null);

			generateAlertLanguageSpecific(RegistrationConstants.ALERT_INFORMATION,
					MessageFormat.format(resourceBundle.getString("JOB_EXECUTION_FAILURE_MSG"), syncJob.getName()));
		});
	}

	private void modifyCronExpression(SyncJobDef syncJob, String cronExpression) {
		if (!jobConfigurationService.isValidCronExpression(cronExpression)) {
			generateAlert(RegistrationConstants.ERROR,
					RegistrationUIConstants.getMessageLanguageSpecific("INVALID_CRON_EXPRESSION"));
			return;
		}
		localConfigService.modifyJob(syncJob.getId(), cronExpression);
		SessionContext.map().put(RegistrationConstants.ISPAGE_NAVIGATION_ALERT_REQ,
				RegistrationConstants.DISABLE);
		if (configUpdateAlert("CRON_EXPRESSION_MODIFIED")) {
			restartController.restart();
		}
		SessionContext.map().put(RegistrationConstants.ISPAGE_NAVIGATION_ALERT_REQ,
				RegistrationConstants.ENABLE);
	}

	private boolean configUpdateAlert(String context) {
		if (!fXComponents.getScene().getRoot().getId().equals("mainBox") && !SessionContext.map()
				.get(RegistrationConstants.ISPAGE_NAVIGATION_ALERT_REQ).equals(RegistrationConstants.ENABLE)) {

			Alert alert = createAlert(AlertType.CONFIRMATION, RegistrationUIConstants.INFORMATION,
					RegistrationUIConstants.getMessageLanguageSpecific("ALERT_NOTE_LABEL"),
					RegistrationUIConstants.getMessageLanguageSpecific(context),
					RegistrationConstants.QUIT_NOW, RegistrationConstants.QUIT_LATER);

			alert.show();
			Rectangle2D screenSize = Screen.getPrimary().getVisualBounds();
			Double xValue = screenSize.getWidth() / 2 - alert.getWidth() + 250;
			Double yValue = screenSize.getHeight() / 2 - alert.getHeight();
			alert.hide();
			alert.setX(xValue);
			alert.setY(yValue);
			alert.showAndWait();
			/* Get Option from user */
			ButtonType result = alert.getResult();
			if (result == ButtonType.OK) {
				return true;
			} else {
				return false;
			}
		}
		return true;
	}

	/** Same columns for the header and every job row: name (grows) | cron | run now. */
	private GridPane createJobRowGrid() {
		GridPane row = new GridPane();
		row.setHgap(24);
		ColumnConstraints nameColumn = new ColumnConstraints();
		nameColumn.setHgrow(Priority.ALWAYS);
		nameColumn.setMinWidth(220);
		ColumnConstraints cronColumn = new ColumnConstraints(290);
		ColumnConstraints runColumn = new ColumnConstraints(130);
		runColumn.setHalignment(HPos.RIGHT);
		row.getColumnConstraints().addAll(nameColumn, cronColumn, runColumn);
		return row;
	}

	private GridPane createGridPane(int size) {
		GridPane gridPane = new GridPane();
		gridPane.getStyleClass().add("jobList");
		ColumnConstraints columnConstraint = new ColumnConstraints();
		columnConstraint.setHgrow(Priority.ALWAYS);
		columnConstraint.setFillWidth(true);
		gridPane.getColumnConstraints().add(columnConstraint);
		return gridPane;
	}

}
