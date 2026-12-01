package io.mosip.registration.controller;

import static io.mosip.registration.constants.RegistrationConstants.EMPTY;
import static io.mosip.registration.constants.RegistrationConstants.HASH;
import static io.mosip.registration.constants.RegistrationConstants.REG_AUTH_PAGE;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;

import io.mosip.kernel.core.idvalidator.exception.InvalidIDException;
import io.mosip.kernel.core.idvalidator.spi.PridValidator;
import io.mosip.kernel.core.logger.spi.Logger;
import io.mosip.registration.event.RegistrationFormEvent;
import io.mosip.registration.config.AppConfig;
import io.mosip.registration.constants.AuditEvent;
import io.mosip.registration.constants.AuditReferenceIdTypes;
import io.mosip.registration.constants.Components;
import io.mosip.registration.constants.ProcessNames;
import io.mosip.registration.constants.RegistrationConstants;
import io.mosip.registration.constants.RegistrationUIConstants;
import io.mosip.registration.context.ApplicationContext;
import io.mosip.registration.context.SessionContext;
import io.mosip.registration.controller.auth.AuthenticationController;
import io.mosip.registration.controller.reg.RegistrationPreviewController;
import io.mosip.registration.dao.MasterSyncDao;
import io.mosip.registration.dto.ErrorResponseDTO;
import io.mosip.registration.dto.RegistrationDTO;
import io.mosip.registration.dto.ResponseDTO;
import io.mosip.registration.dto.SuccessResponseDTO;
import io.mosip.registration.dto.schema.ProcessSpecDto;
import io.mosip.registration.dto.schema.UiFieldDTO;
import io.mosip.registration.dto.schema.UiScreenDTO;
import io.mosip.registration.entity.LocationHierarchy;
import io.mosip.registration.exception.RegBaseCheckedException;
import io.mosip.registration.exception.RegistrationExceptionConstants;
import io.mosip.registration.service.sync.PreRegistrationDataSyncService;
import io.mosip.registration.util.control.FxControl;
import io.mosip.registration.util.control.impl.BiometricFxControl;
import io.mosip.registration.util.control.impl.ButtonFxControl;
import io.mosip.registration.util.control.impl.CheckBoxFxControl;
import io.mosip.registration.util.control.impl.DOBAgeFxControl;
import io.mosip.registration.util.control.impl.DOBFxControl;
import io.mosip.registration.util.control.impl.DocumentFxControl;
import io.mosip.registration.util.control.impl.DropDownFxControl;
import io.mosip.registration.util.control.impl.HtmlFxControl;
import io.mosip.registration.util.control.impl.TextFieldFxControl;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.ListChangeListener;
import javafx.concurrent.Service;
import javafx.concurrent.Task;
import javafx.concurrent.WorkerStateEvent;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.RowConstraints;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebView;
import javafx.stage.Stage;
import lombok.SneakyThrows;

/**
 * {@code GenericController} is to capture the demographic/demo/Biometric
 * details
 *
 * @author YASWANTH S
 * @since 1.0.0
 *
 */

@Controller
public class GenericController extends BaseController {

	protected static final Logger LOGGER = AppConfig.getLogger(GenericController.class);

	private static final String TAB_LABEL_ERROR_CLASS = "tabErrorLabel";
	/** Style class on the node of a field that blocks the current step (red label/border, see application.css). */
	private static final String FIELD_INVALID_CLASS = "fieldInvalid";
	/** How many field names the step error line lists before summarising the rest as "+N more". */
	private static final int MAX_LISTED_INVALID_FIELDS = 4;
	/** True once Continue was refused on the current step: field edits then re-check the step and update the error line. */
	private boolean stepErrorShown;
	private static final String LABEL_CLASS = "additionaInfoReqIdLabel";
	private static final String NAV_LABEL_CLASS = "navigationLabel";
	private static final String TEXTFIELD_CLASS = "preregFetchBtnStyle";
	private static final String CONTROLTYPE_TEXTFIELD = "textbox";
	private static final String CONTROLTYPE_BIOMETRICS = "biometrics";
	private static final String CONTROLTYPE_DOCUMENTS = "fileupload";
	private static final String CONTROLTYPE_DROPDOWN = "dropdown";
	private static final String CONTROLTYPE_CHECKBOX = "checkbox";
	private static final String CONTROLTYPE_BUTTON = "button";
	private static final String CONTROLTYPE_DOB = "date";
	private static final String CONTROLTYPE_DOB_AGE = "ageDate";
	private static final String CONTROLTYPE_HTML = "html";

	/**
	 * Top most Grid pane in FXML
	 */
	@FXML
	private GridPane genericScreen;

	@FXML
	private AnchorPane anchorPane;

	@FXML
	private AnchorPane navigationAnchorPane;

	/** Step rail of the registration wizard; optional (layouts without it keep the visible tab headers). */
	@FXML
	private VBox stepRail;

	private static final String STEP_TABS_CLASS = "stepTabs";
	private static final String STEP_ITEM_CLASS = "stepItem";
	private static final String STEP_CURRENT_CLASS = "stepCurrent";
	private static final String STEP_COMPLETED_CLASS = "stepCompleted";
	private static final String STEP_DISABLED_CLASS = "stepDisabled";
	private static final String STEP_ERROR_CLASS = "stepError";
	private static final String STEP_PROGRESS_KEY = "stepProgress";

	@FXML
	private Button next;

	@FXML
	private Button authenticate;

	@FXML
	private Label notification;
	
	private ProgressIndicator progressIndicator;

	@Autowired
	private AuthenticationController authenticationController;

	@Autowired
	private MasterSyncDao masterSyncDao;

	@Autowired
	private RegistrationPreviewController registrationPreviewController;

	@Autowired
	private PridValidator<String> pridValidatorImpl;

	@Autowired
	private PreRegistrationDataSyncService preRegistrationDataSyncService;
	
	private static TreeMap<Integer, UiScreenDTO> orderedScreens = new TreeMap<>();
	private static Map<String, FxControl> fxControlMap = new HashMap<String, FxControl>();
	private Stage keyboardStage;
	private boolean keyboardVisible = false;
	private String previousId;
	private Integer additionalInfoReqIdScreenOrder = null;
	public static Map<String, TreeMap<Integer, String>> hierarchyLevels = new HashMap<String, TreeMap<Integer, String>>();
	public static Map<String, TreeMap<Integer, String>> currentHierarchyMap = new HashMap<String, TreeMap<Integer, String>>();
	public static List<UiFieldDTO> fields = new ArrayList<>();

	public static Map<String, FxControl> getFxControlMap() {
		return fxControlMap;
	}
	
	public void disableAuthenticateButton(boolean disable) {
		authenticate.setDisable(disable);
	}
	
	private void initialize(RegistrationDTO registrationDTO) {
		stepErrorShown = false;
		orderedScreens.clear();
		fxControlMap.clear();
		hierarchyLevels.clear();
		currentHierarchyMap.clear();
		fillHierarchicalLevelsByLanguage();
		anchorPane.prefWidthProperty().bind(genericScreen.widthProperty());
		anchorPane.prefHeightProperty().bind(genericScreen.heightProperty());
		fields = getAllFields(registrationDTO.getProcessId(), registrationDTO.getIdSchemaVersion());
		additionalInfoReqIdScreenOrder = null;
	}

	private void fillHierarchicalLevelsByLanguage() {
		for(String langCode : getConfiguredLangCodes()) {
			TreeMap<Integer, String> hierarchicalData = new TreeMap<>();
			List<LocationHierarchy> hierarchies = masterSyncDao.getAllLocationHierarchy(langCode);
			hierarchies.forEach( hierarchy -> {
				hierarchicalData.put(hierarchy.getHierarchyLevel(), hierarchy.getHierarchyLevelName());
			});
			hierarchyLevels.put(langCode, hierarchicalData);
		}
	}

	private HBox getPreRegistrationFetchComponent() {
		String langCode = getRegistrationDTOFromSession().getSelectedLanguagesByApplicant().get(0);

		HBox hBox = new HBox();
		hBox.setAlignment(Pos.CENTER_LEFT);
		hBox.setPrefWidth(200);

		// label above the input row, like every other form field
		VBox field = new VBox(6);
		HBox inputRow = new HBox(12);
		inputRow.setAlignment(Pos.CENTER_LEFT);
		hBox.getChildren().add(field);

		Label label = new Label();
		label.getStyleClass().add(LABEL_CLASS);
		label.setId("preRegistrationLabel");
		label.setText(ApplicationContext.getBundle(langCode, RegistrationConstants.LABELS)
				.getString("applicationId"));
		field.getChildren().addAll(label, inputRow);
		TextField textField = new TextField();
		textField.setId("preRegistrationId");
		textField.getStyleClass().add(TEXTFIELD_CLASS);
		inputRow.getChildren().add(textField);
		Button button = new Button();
		button.setId("fetchBtn");
		button.getStyleClass().add("contiuneButton");
		button.setText(ApplicationContext.getBundle(langCode, RegistrationConstants.LABELS)
				.getString("fetch"));

		button.setOnAction(event -> {
			executePreRegFetchTask(textField);
		});

		inputRow.getChildren().add(button);
		progressIndicator = new ProgressIndicator();
		progressIndicator.setId("progressIndicator");
		progressIndicator.setVisible(false);
		inputRow.getChildren().add(progressIndicator);
		return hBox;
	}

	private void executePreRegFetchTask(TextField textField) {
		genericScreen.setDisable(true);
		progressIndicator.setVisible(true);

		Service<Void> taskService = new Service<Void>() {
			@Override
			protected Task<Void> createTask() {
				return new Task<Void>() {
					/*
					 * (non-Javadoc)
					 * 
					 * @see javafx.concurrent.Task#call()
					 */
					@Override
					protected Void call() {
						Platform.runLater(() -> {
							boolean isValid = false;
							try {
								isValid = pridValidatorImpl.validateId(textField.getText());
							} catch (InvalidIDException invalidIDException) { isValid = false; }

							if(!isValid) {
								generateAlertLanguageSpecific(RegistrationConstants.ERROR, RegistrationUIConstants.PRE_REG_ID_NOT_VALID);
								return;
							}
							ResponseDTO responseDTO = preRegistrationDataSyncService.getPreRegistration(textField.getText(), false);
							
							if (responseDTO.getErrorResponseDTOs() != null
									&& !responseDTO.getErrorResponseDTOs().isEmpty()
									&& responseDTO.getErrorResponseDTOs().get(0).getMessage() != null
									&& responseDTO.getErrorResponseDTOs().get(0).getMessage()
											.equalsIgnoreCase(RegistrationConstants.CONSUMED_PRID_ERROR_CODE)) {
								generateAlertLanguageSpecific(RegistrationConstants.ERROR, RegistrationConstants.PRE_REG_CONSUMED_PACKET_ERROR);
								return;
							}
							
							try {
								loadPreRegSync(responseDTO);
								if (responseDTO.getSuccessResponseDTO() != null) {
									getRegistrationDTOFromSession().setPreRegistrationId(textField.getText());
									getRegistrationDTOFromSession().setAppId(textField.getText());
									TabPane tabPane = (TabPane) anchorPane.lookup(HASH+getRegistrationDTOFromSession().getRegistrationId());
									tabPane.setId(textField.getText());
									getRegistrationDTOFromSession().setRegistrationId(textField.getText());
								}
							} catch (RegBaseCheckedException exception) {
								generateAlertLanguageSpecific(RegistrationConstants.ERROR, RegistrationConstants.PRE_REG_TO_GET_PACKET_ERROR);
							}
						});
						return null;
					}
				};
			}
		};

		progressIndicator.progressProperty().bind(taskService.progressProperty());
		taskService.start();
		taskService.setOnSucceeded(new EventHandler<WorkerStateEvent>() {
			@Override
			public void handle(WorkerStateEvent workerStateEvent) {
				genericScreen.setDisable(false);
				progressIndicator.setVisible(false);
			}
		});
		taskService.setOnFailed(new EventHandler<WorkerStateEvent>() {
			@Override
			public void handle(WorkerStateEvent t) {
				LOGGER.debug("Pre Registration Fetch failed");
				genericScreen.setDisable(false);
				progressIndicator.setVisible(false);
			}
		});
	}

	private HBox getAdditionalInfoRequestIdComponent() {
		String langCode = getRegistrationDTOFromSession().getSelectedLanguagesByApplicant().get(0);
		HBox hBox = new HBox();
		hBox.setAlignment(Pos.CENTER_LEFT);
		hBox.setSpacing(20);
		hBox.setPrefHeight(100);
		hBox.setPrefWidth(200);
		Label label = new Label();
		label.getStyleClass().add(LABEL_CLASS);
		label.setId("additionalInfoRequestIdLabel");
		label.setText(ApplicationContext.getBundle(langCode, RegistrationConstants.LABELS)
				.getString("additionalInfoRequestId"));
		hBox.getChildren().add(label);
		TextField textField = new TextField();
		textField.setId("additionalInfoRequestId");
		textField.getStyleClass().add(TEXTFIELD_CLASS);
		hBox.getChildren().add(textField);

		textField.textProperty().addListener((observable, oldValue, newValue) -> {
			getRegistrationDTOFromSession().setAdditionalInfoReqId(newValue);
			getRegistrationDTOFromSession().setAppId(newValue.split("-")[0]);
			TabPane tabPane = (TabPane) anchorPane.lookup(HASH+getRegistrationDTOFromSession().getRegistrationId());
			tabPane.setId(getRegistrationDTOFromSession().getAppId());
			getRegistrationDTOFromSession().setRegistrationId(getRegistrationDTOFromSession().getAppId());
		});

		return hBox;
	}

	private boolean isAdditionalInfoRequestIdProvided(UiScreenDTO screenDTO) {
		Node node =  anchorPane.lookup("#additionalInfoRequestId");
		if(node == null) {
			LOGGER.debug("#additionalInfoRequestId component is not created!");
			return true; //as the element is not present, it's either not required / enabled.
		}

		TextField textField = (TextField) node;
		boolean provided = (textField.getText() != null && !textField.getText().isBlank());

		if(screenDTO.getOrder() < additionalInfoReqIdScreenOrder)
			return true; //bypass check as current screen order is less than the screen it is displayed in.

		if (!provided) {
			showHideErrorNotification(ApplicationContext.getBundle(ApplicationContext.applicationLanguage(), RegistrationConstants.MESSAGES)
					.getString(RegistrationUIConstants.ADDITIONAL_INFO_REQ_ID_MISSING));
		}
		return provided;
	}

	private void loadPreRegSync(ResponseDTO responseDTO) throws RegBaseCheckedException{
		auditFactory.audit(AuditEvent.REG_DEMO_PRE_REG_DATA_FETCH, Components.REG_DEMO_DETAILS, SessionContext.userId(),
				AuditReferenceIdTypes.USER_ID.getReferenceTypeId());
		
		SuccessResponseDTO successResponseDTO = responseDTO.getSuccessResponseDTO();
		List<ErrorResponseDTO> errorResponseDTOList = responseDTO.getErrorResponseDTOs();

		if (errorResponseDTOList != null && !errorResponseDTOList.isEmpty() || 
				successResponseDTO==null || 
				successResponseDTO.getOtherAttributes() == null || 
				!successResponseDTO.getOtherAttributes().containsKey(RegistrationConstants.REGISTRATION_DTO)) {
			throw new RegBaseCheckedException(RegistrationExceptionConstants.PRE_REG_SYNC_FAIL.getErrorCode(),
					RegistrationExceptionConstants.PRE_REG_SYNC_FAIL.getErrorMessage());
		}

		for (UiScreenDTO screenDTO : orderedScreens.values()) {
			for (UiFieldDTO field : screenDTO.getFields()) {
				FxControl fxControl = getFxControl(field.getId());
				if (fxControl != null) {
					switch (fxControl.getUiSchemaDTO().getType()) {
						case "biometricsType":
							break;
						case "documentType":
							fxControl.selectAndSet(getRegistrationDTOFromSession().getDocuments().get(field.getId()));
							break;
						default:
							fxControl.selectAndSet(getRegistrationDTOFromSession().getDemographics().get(field.getId()));
							//it will read data from field components and set it in registrationDTO along with selectedCodes and ageGroups
							//kind of supporting data
							fxControl.setData(getRegistrationDTOFromSession().getDemographics().get(field.getId()));
							break;
					}
				}
			}
		}
	}


	private void getScreens(List<UiScreenDTO> screenDTOS) {
		screenDTOS.forEach( dto -> {
			orderedScreens.put(dto.getOrder(), dto);
		});
	}

	private Map<String, List<UiFieldDTO>> getFieldsBasedOnAlignmentGroup(List<UiFieldDTO> screenFields) {
		Map<String, List<UiFieldDTO>> groupedScreenFields = new LinkedHashMap<>();
		if(screenFields == null || screenFields.isEmpty())
			return groupedScreenFields;

		//Applies only during Update flow
		if(getRegistrationDTOFromSession().getUpdatableFieldGroups() != null) {
			screenFields = screenFields.stream()
					.filter(f -> f.getGroup() != null && (getRegistrationDTOFromSession().getUpdatableFieldGroups().contains(f.getGroup()) ||
							getRegistrationDTOFromSession().getDefaultUpdatableFieldGroups().contains(f.getGroup())) )
					.collect(Collectors.toList());
			screenFields.forEach(f -> { getRegistrationDTOFromSession().getUpdatableFields().add(f.getId()); });
		}

		screenFields.forEach( field -> {
				String alignmentGroup = field.getAlignmentGroup() == null ? field.getId()+"TemplateGroup"
						: field.getAlignmentGroup();

				if(field.isInputRequired()) {
					if(!groupedScreenFields.containsKey(alignmentGroup))
						groupedScreenFields.put(alignmentGroup, new LinkedList<UiFieldDTO>());

					groupedScreenFields.get(alignmentGroup).add(field);
				}
		});
		return groupedScreenFields;
	}

	private GridPane getScreenGridPane(String screenName) {
		GridPane gridPane = new GridPane();
		gridPane.setId(screenName);
		RowConstraints topRowConstraints = new RowConstraints();
		topRowConstraints.setPercentHeight(2);
		RowConstraints midRowConstraints = new RowConstraints();
		midRowConstraints.setPercentHeight(96);
		RowConstraints bottomRowConstraints = new RowConstraints();
		bottomRowConstraints.setPercentHeight(2);
		gridPane.getRowConstraints().addAll(topRowConstraints,midRowConstraints, bottomRowConstraints);

		ColumnConstraints columnConstraint1 = new ColumnConstraints();
		columnConstraint1.setPercentWidth(3);
		ColumnConstraints columnConstraint2 = new ColumnConstraints();
		columnConstraint2.setPercentWidth(94);
		ColumnConstraints columnConstraint3 = new ColumnConstraints();
		columnConstraint3.setPercentWidth(3);

		gridPane.getColumnConstraints().addAll(columnConstraint1, columnConstraint2,
				columnConstraint3);

		return gridPane;
	}

	private GridPane getScreenGroupGridPane(String id, GridPane screenGridPane) {
		GridPane groupGridPane = new GridPane();
		groupGridPane.setId(id);
		groupGridPane.prefWidthProperty().bind(screenGridPane.widthProperty());
		groupGridPane.getColumnConstraints().clear();
		ColumnConstraints columnConstraint = new ColumnConstraints();
		columnConstraint.setPercentWidth(100);
		groupGridPane.getColumnConstraints().add(columnConstraint);
		groupGridPane.setHgap(24);
		groupGridPane.setVgap(24);
		return groupGridPane;
	}

	private void addNavigationButtons(ProcessSpecDto processSpecDto) {

		Label navigationLabel = new Label();
		navigationLabel.getStyleClass().add(NAV_LABEL_CLASS);
		navigationLabel.setText(processSpecDto.getLabel().get(ApplicationContext.applicationLanguage()));
		navigationLabel.prefWidthProperty().bind(navigationAnchorPane.widthProperty());
		navigationLabel.setWrapText(true);

		navigationAnchorPane.getChildren().add(navigationLabel);
		AnchorPane.setTopAnchor(navigationLabel, 5.0);
		AnchorPane.setLeftAnchor(navigationLabel, 10.0);

		next.setOnAction(getNextActionHandler());
		authenticate.setOnAction(getRegistrationAuthActionHandler());
	}

	/*private String getScreenName(Tab tab) {
		return tab.getId().replace("_tab", EMPTY);
	}*/

	private boolean refreshScreenVisibility(String screenName) {
		boolean atLeastOneVisible = true;
		Optional<UiScreenDTO> screenDTO = orderedScreens.values()
				.stream()
				.filter(screen -> screen.getName().equals(screenName))
				.findFirst();

		if(screenDTO.isPresent()) {
			LOGGER.info("Refreshing Screen: {}", screenName);
			screenDTO.get().getFields().forEach( field -> {
				FxControl fxControl = getFxControl(field.getId());
				if(fxControl != null)
					fxControl.refresh();
			});

			atLeastOneVisible = screenDTO.get()
					.getFields()
					.stream()
					.anyMatch( field -> getFxControl(field.getId()) != null && getFxControl(field.getId()).getNode().isVisible() );
		}
		LOGGER.info("Screen refreshed, Screen: {} visible : {}", screenName, atLeastOneVisible);
		return atLeastOneVisible;
	}

	private EventHandler getNextActionHandler() {
		return new EventHandler<ActionEvent>() {
			@Override
			public void handle(ActionEvent event) {
				TabPane tabPane = (TabPane) anchorPane.lookup(HASH+getRegistrationDTOFromSession().getRegistrationId());
				int selectedIndex = tabPane.getSelectionModel().getSelectedIndex();
				while(selectedIndex < tabPane.getTabs().size()) {
					selectedIndex++;
					String newScreenName = tabPane.getTabs().get(selectedIndex).getId().replace("_tab", EMPTY);
					tabPane.getTabs().get(selectedIndex).setDisable(!refreshScreenVisibility(newScreenName));
					if(!tabPane.getTabs().get(selectedIndex).isDisabled()) {
						tabPane.getSelectionModel().select(selectedIndex);
						break;
					}
				}
			}
		};
	}

	private EventHandler getRegistrationAuthActionHandler() {
		return new EventHandler<ActionEvent>() {
			@SneakyThrows
			@Override
			public void handle(ActionEvent event) {
				TabPane tabPane = (TabPane) anchorPane.lookup(HASH+getRegistrationDTOFromSession().getRegistrationId());
				String incompleteScreen = getInvalidScreenName(tabPane);

				if(incompleteScreen == null) {
					generateAlert(RegistrationConstants.ERROR, incompleteScreen +" Screen with ERROR !");
					return;
				}
				authenticationController.goToNextPage();
			}
		};
	}

	private void setTabSelectionChangeEventHandler(TabPane tabPane) {

		tabPane.getSelectionModel().selectedIndexProperty().addListener(new ChangeListener<Number>(){
			@Override
			public void changed(ObservableValue<? extends Number> observable, Number oldValue, Number newValue) {
				LOGGER.debug("Old selection : {} New Selection : {}", oldValue, newValue);
				
				if (isKeyboardVisible() && keyboardStage != null) {
					keyboardStage.close();
				}

				int newSelection = newValue.intValue() < 0 ? 0 : newValue.intValue();
				final String newScreenName = tabPane.getTabs().get(newSelection).getId().replace("_tab", EMPTY);

				//Hide continue button in preview page
				next.setVisible(newScreenName.equals("AUTH") ? false : true);
				authenticate.setVisible(newScreenName.equals("AUTH") ? true : false);

				if(oldValue.intValue() < 0) {
					tabPane.getSelectionModel().selectFirst();
					return;
				}

				//request to load Preview / Auth page, allowed only when no errors are found in visible screens
				if((newScreenName.equals("AUTH") || newScreenName.equals("PREVIEW"))) {
					String invalidScreenName = getInvalidScreenName(tabPane);
					if(invalidScreenName.equals(EMPTY)) {
						notification.setVisible(false);
						tabPane.getTabs().get(oldValue.intValue()).getStyleClass().remove(TAB_LABEL_ERROR_CLASS);
						loadPreviewOrAuthScreen(tabPane, tabPane.getTabs().get(newValue.intValue()));
						return;
					}
					else {
						tabPane.getSelectionModel().select(oldValue.intValue());
						return;
					}
				}

				//Refresh screen visibility
				tabPane.getTabs().get(newSelection).setDisable(!refreshScreenVisibility(newScreenName));
				boolean isSelectedDisabledTab = tabPane.getTabs().get(newSelection).isDisabled();

				//selecting disabled tab, take no action, stay in the same screen
				if(isSelectedDisabledTab) {
					tabPane.getSelectionModel().select(oldValue.intValue());
					return;
				}

				//traversing back is allowed without a need to validate current / next screen
				if(oldValue.intValue() > newSelection) {
					tabPane.getSelectionModel().select(newValue.intValue());
					return;
				}

				//traversing forward is always one step next
				if(!isScreenValid(tabPane.getTabs().get(oldValue.intValue()).getId())) {
					LOGGER.error("Current screen is not fully valid : {}", oldValue.intValue());
					tabPane.getSelectionModel().select(oldValue.intValue());
					return;
				}

				tabPane.getTabs().get(oldValue.intValue()).getStyleClass().remove(TAB_LABEL_ERROR_CLASS);
				//tabPane.getSelectionModel().select(newSelection);
				tabPane.getSelectionModel().select(getNextSelection(tabPane, oldValue.intValue(), newSelection));
			}
		});
	}

	private int getNextSelection(TabPane tabPane, int oldSelection, int newSelection) {
		if (newSelection-oldSelection <= 1) {
			return newSelection;
		} 
		for (int i = oldSelection + 1; i < newSelection; i++) {
			if (!tabPane.getTabs().get(i).isDisabled()) {
				return oldSelection;
			}
		}		
		return newSelection;
	}
	
	private boolean isScreenValid(final String screenName) {
		Optional<UiScreenDTO> result = orderedScreens.values()
				.stream().filter(screen -> screen.getName().equals(screenName.replace("_tab", EMPTY))).findFirst();

		boolean isValid = true;
		if(result.isPresent()) {

			if(!isAdditionalInfoRequestIdProvided(result.get())) {
				showHideErrorNotification(ApplicationContext.getBundle(ApplicationContext.applicationLanguage(), RegistrationConstants.MESSAGES)
						.getString(RegistrationUIConstants.ADDITIONAL_INFO_REQ_ID_MISSING));
				return false;
			}

			List<UiFieldDTO> invalidFields = getInvalidFields(result.get());
			markInvalidFields(result.get(), invalidFields);
			if (!invalidFields.isEmpty()) {
				invalidFields.forEach(field -> LOGGER.error("Screen validation , fieldId : {} has invalid value", field.getId()));
				showInvalidFieldNotification(invalidFields);
				scrollToField(getFxControl(invalidFields.get(0).getId()).getNode());
				isValid = false;
			}
		}
		if (isValid) {
			showHideErrorNotification(null);
			auditFactory.audit(AuditEvent.REG_NAVIGATION, Components.REGISTRATION_CONTROLLER,
					SessionContext.userContext().getUserId(), AuditReferenceIdTypes.USER_ID.getReferenceTypeId());
		}
		return isValid;
	}
	
	public Label getNotification() {
		return notification;
	}

	public void setNotification(Label notification) {
		this.notification = notification;
	}

	/** Fields of the screen that block Continue, in screen order. */
	private List<UiFieldDTO> getInvalidFields(UiScreenDTO screen) {
		return screen.getFields().stream()
				.filter(field -> getFxControl(field.getId()) != null && !getFxControl(field.getId()).canContinue())
				.collect(Collectors.toList());
	}

	/** Highlights every blocking field of the screen and clears the highlight from the others. */
	private void markInvalidFields(UiScreenDTO screen, List<UiFieldDTO> invalidFields) {
		for (UiFieldDTO field : screen.getFields()) {
			FxControl control = getFxControl(field.getId());
			if (control == null || control.getNode() == null)
				continue;
			control.getNode().getStyleClass().remove(FIELD_INVALID_CLASS);
			if (invalidFields.contains(field))
				control.getNode().getStyleClass().add(FIELD_INVALID_CLASS);
		}
	}

	/**
	 * One line naming everything that blocks the step: the field's own reason when a single field blocks it and can
	 * say why (exception photo, document types), otherwise the labels of all blocking fields.
	 */
	private void showInvalidFieldNotification(List<UiFieldDTO> invalidFields) {
		stepErrorShown = true;
		String language = ApplicationContext.applicationLanguage();
		List<String> names = invalidFields.stream()
				.map(field -> field.getLabel() == null ? field.getId() : field.getLabel().getOrDefault(language, field.getId()))
				.collect(Collectors.toList());
		String reason = getFxControl(invalidFields.get(0).getId()).getInvalidReason();
		String text;
		if (invalidFields.size() == 1 && reason != null && !reason.isBlank()) {
			text = reason;
		} else {
			List<String> listed = new ArrayList<>(names.subList(0, Math.min(names.size(), MAX_LISTED_INVALID_FIELDS)));
			if (names.size() > MAX_LISTED_INVALID_FIELDS) {
				listed.add(getMessageOrDefault("SCREEN_FIELDS_MORE", "+{0} more")
						.replace("{0}", String.valueOf(names.size() - MAX_LISTED_INVALID_FIELDS)));
			}
			text = getMessageOrDefault("SCREEN_FIELDS_TO_FIX", "Complete or correct the highlighted fields to continue:")
					+ " " + String.join(", ", listed);
		}
		Tooltip toolTip = new Tooltip(String.join("\n", names));
		toolTip.setWrapText(true);
		notification.setTooltip(toolTip);
		notification.setText(text);
	}

	private String getMessageOrDefault(String key, String fallback) {
		java.util.ResourceBundle bundle = ApplicationContext.getBundle(ApplicationContext.applicationLanguage(), RegistrationConstants.MESSAGES);
		return bundle != null && bundle.containsKey(key) ? bundle.getString(key) : fallback;
	}

	/** Scrolls the step's scroll pane so the node is in view (top of the node with a little room above). */
	private void scrollToField(Node node) {
		if (node == null)
			return;
		javafx.scene.Parent parent = node.getParent();
		while (parent != null && !(parent instanceof ScrollPane))
			parent = parent.getParent();
		if (parent == null || ((ScrollPane) parent).getContent() == null)
			return;
		ScrollPane scrollPane = (ScrollPane) parent;
		Node content = scrollPane.getContent();
		double contentHeight = content.getLayoutBounds().getHeight();
		double viewportHeight = scrollPane.getViewportBounds().getHeight();
		if (contentHeight <= viewportHeight)
			return;
		double nodeTop = content.sceneToLocal(node.localToScene(node.getLayoutBounds())).getMinY();
		double target = (nodeTop - 24) / (contentHeight - viewportHeight);
		scrollPane.setVvalue(Math.max(scrollPane.getVmin(), Math.min(scrollPane.getVmax(), target)));
	}

	/**
	 * After Continue was refused, re-checks the current step whenever a field changes so the highlight and the error
	 * line follow the operator's corrections (and disappear once the step is complete).
	 */
	public void revalidateCurrentStep() {
		if (!stepErrorShown || anchorPane == null || getRegistrationDTOFromSession() == null)
			return;
		Node lookup = anchorPane.lookup(HASH + getRegistrationDTOFromSession().getRegistrationId());
		if (!(lookup instanceof TabPane))
			return;
		// selectedIndex, not selectedItem: a refused Continue re-selects the old step from inside the index listener,
		// after which selectedItem can still point at the step that was refused
		TabPane tabPane = (TabPane) lookup;
		int index = tabPane.getSelectionModel().getSelectedIndex();
		if (index < 0 || index >= tabPane.getTabs().size())
			return;
		Tab tab = tabPane.getTabs().get(index);
		Optional<UiScreenDTO> screen = orderedScreens.values().stream()
				.filter(s -> s.getName().equals(tab.getId().replace("_tab", EMPTY))).findFirst();
		if (screen.isEmpty())
			return;
		List<UiFieldDTO> invalidFields = getInvalidFields(screen.get());
		markInvalidFields(screen.get(), invalidFields);
		if (invalidFields.isEmpty()) {
			showHideErrorNotification(null);
			tab.getStyleClass().remove(TAB_LABEL_ERROR_CLASS);
		} else {
			showInvalidFieldNotification(invalidFields);
		}
	}

	public void showHideErrorNotification(String fieldName) {
		if (fieldName == null)
			stepErrorShown = false;
		Tooltip toolTip = new Tooltip(fieldName);
		toolTip.prefWidthProperty().bind(notification.widthProperty());
		toolTip.setWrapText(true);
		notification.setTooltip(toolTip);
		notification.setText((fieldName == null) ? EMPTY : ApplicationContext.getBundle(ApplicationContext.applicationLanguage(), RegistrationConstants.MESSAGES)
				.getString("SCREEN_VALIDATION_ERROR") + " [ " + fieldName + " ]");
	}
	
	private String getInvalidScreenName(TabPane tabPane) {
		String errorScreen = EMPTY;
		for(UiScreenDTO screen : orderedScreens.values()) {
			LOGGER.error("Started to validate screen : {} ", screen.getName());

			if(!isAdditionalInfoRequestIdProvided(screen)) {
				LOGGER.error("Screen validation failed {}, Additional Info request Id is required", screen.getName());
				errorScreen = screen.getName();
				break;
			}

			List<UiFieldDTO> invalidFields = getInvalidFields(screen);
			markInvalidFields(screen, invalidFields);
			boolean anyInvalidField = !invalidFields.isEmpty();
			if (anyInvalidField) {
				// tell the operator what blocks the step, like isScreenValid does when moving between steps
				showInvalidFieldNotification(invalidFields);
			}

			Optional<Tab> result = tabPane.getTabs().stream()
					.filter(t -> t.getId().equalsIgnoreCase(screen.getName()+"_tab"))
					.findFirst();
			if (anyInvalidField && result.isPresent()) {
				LOGGER.error("Screen validation failed {}", screen.getName());
				errorScreen = screen.getName();
				result.get().getStyleClass().add(TAB_LABEL_ERROR_CLASS);
				break;
			}
			else if (result.isPresent())
				result.get().getStyleClass().remove(TAB_LABEL_ERROR_CLASS);
		}
		return errorScreen;
	}

	private TabPane createTabPane(ProcessSpecDto processSpecDto) {
		TabPane tabPane = new TabPane();
		tabPane.setId(getRegistrationDTOFromSession().getRegistrationId());
		tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
		// Fill the wizard card through anchors. Binding the pref size to the card's size feeds back into the
		// card's own min size (AnchorPane uses an un-anchored child's pref size), so it grew on every layout pass.
		AnchorPane.setTopAnchor(tabPane, 0.0);
		AnchorPane.setRightAnchor(tabPane, 0.0);
		AnchorPane.setBottomAnchor(tabPane, 0.0);
		AnchorPane.setLeftAnchor(tabPane, 0.0);
		tabPane.setMinSize(0, 0);

		setTabSelectionChangeEventHandler(tabPane);
		// listeners outside the form (e.g. the applicant display) follow the current step
		tabPane.getSelectionModel().selectedIndexProperty().addListener((observable, oldValue, newValue) ->
				RegistrationFormEvent.publish(RegistrationFormEvent.Type.STEP_CHANGED, tabPane.getId()));
		anchorPane.getChildren().add(tabPane);
		addNavigationButtons(processSpecDto);
		return tabPane;
	}

	/**
	 * Builds the wizard step rail from the tabs of the process (whatever screens the process / UI spec defines,
	 * plus preview and authentication). The TabPane stays the single source of truth: a click on a step selects
	 * its tab, so the existing selection handler still validates and may veto the move; the rail only reflects
	 * the TabPane state (selection, disabled tabs, tabs flagged with errors). Rebuilt if the tab list changes.
	 */
	private void buildStepRail(TabPane tabPane) {
		if (stepRail == null || tabPane == null) {
			return;
		}
		if (!tabPane.getStyleClass().contains(STEP_TABS_CLASS)) {
			tabPane.getStyleClass().add(STEP_TABS_CLASS);
			tabPane.getTabs().addListener((ListChangeListener<Tab>) change -> buildStepRail(tabPane));
			tabPane.getSelectionModel().selectedIndexProperty()
					.addListener((observable, oldValue, newValue) -> refreshStepRail(tabPane));
		}

		stepRail.getChildren().clear();
		VBox steps = new VBox();
		steps.getStyleClass().add("stepList");
		for (int index = 0; index < tabPane.getTabs().size(); index++) {
			Tab tab = tabPane.getTabs().get(index);
			Label badge = new Label(String.valueOf(index + 1));
			badge.getStyleClass().add("stepBadge");
			badge.setMinWidth(Region.USE_PREF_SIZE);
			Label title = new Label();
			title.textProperty().bind(tab.textProperty());
			title.setWrapText(true);
			title.getStyleClass().add("stepTitle");
			HBox item = new HBox(badge, title);
			item.setAlignment(Pos.CENTER_LEFT);
			item.getStyleClass().add(STEP_ITEM_CLASS);
			item.setUserData(tab);
			item.setOnMouseClicked(event -> {
				if (!tab.isDisabled()) {
					tabPane.getSelectionModel().select(tab);
				}
			});
			if (tab.getProperties().putIfAbsent(STEP_ITEM_CLASS, Boolean.TRUE) == null) {
				tab.disableProperty().addListener((observable, oldValue, newValue) -> refreshStepRail(tabPane));
				tab.getStyleClass().addListener((ListChangeListener<String>) change -> refreshStepRail(tabPane));
			}
			steps.getChildren().add(item);
		}
		ProgressBar progress = new ProgressBar(0);
		progress.setMaxWidth(Double.MAX_VALUE);
		progress.getStyleClass().add("stepProgressBar");
		// one label per word / number: JavaFX misplaces spaces next to digits inside right-to-left text, while an
		// HBox of tokens mirrors correctly ("Step 2 of 6" / "الخطوة 2 من 6")
		HBox progressLabel = new HBox();
		progressLabel.setId("stepProgressText");
		progressLabel.getStyleClass().add("stepProgressLabel");
		stepRail.getChildren().addAll(steps, progress, progressLabel);
		refreshStepRail(tabPane);
	}

	private void refreshStepRail(TabPane tabPane) {
		if (stepRail == null || stepRail.getChildren().size() < 3) {
			return;
		}
		VBox steps = (VBox) stepRail.getChildren().get(0);
		int count = tabPane.getTabs().size();
		int selected = tabPane.getSelectionModel().getSelectedIndex();
		for (Node node : steps.getChildren()) {
			if (!(node instanceof HBox) || !(node.getUserData() instanceof Tab)) {
				continue;
			}
			Tab tab = (Tab) node.getUserData();
			int index = tabPane.getTabs().indexOf(tab);
			node.getStyleClass().removeAll(STEP_CURRENT_CLASS, STEP_COMPLETED_CLASS, STEP_DISABLED_CLASS, STEP_ERROR_CLASS);
			Label badge = (Label) ((HBox) node).getChildren().get(0);
			badge.setText(String.valueOf(index + 1));
			if (index == selected) {
				node.getStyleClass().add(STEP_CURRENT_CLASS);
			} else if (index >= 0 && index < selected) {
				node.getStyleClass().add(STEP_COMPLETED_CLASS);
				badge.setText("\u2713");
			}
			if (tab.isDisabled()) {
				// a step switched off by the process rules is skipped, not completed
				node.getStyleClass().remove(STEP_COMPLETED_CLASS);
				node.getStyleClass().add(STEP_DISABLED_CLASS);
				badge.setText("\u2013");
			}
			if (tab.getStyleClass().contains(TAB_LABEL_ERROR_CLASS)) {
				node.getStyleClass().add(STEP_ERROR_CLASS);
				badge.setText("!");
			}
		}
		ProgressBar progress = (ProgressBar) stepRail.getChildren().get(1);
		HBox progressLabel = (HBox) stepRail.getChildren().get(2);
		int position = Math.max(selected, 0) + 1;
		progress.setProgress(count <= 1 ? 1.0 : (double) (position - 1) / (count - 1));
		String progressText = MessageFormat.format(getLabelOrDefault(STEP_PROGRESS_KEY, "{0} / {1}"), position, count);
		setTokenizedText(progressLabel, progressText, "stepProgressToken");
	}

	public void populateScreens() throws Exception {
		RegistrationDTO registrationDTO = getRegistrationDTOFromSession();
		LOGGER.debug("Populating Dynamic screens for process : {}", registrationDTO.getProcessId());
		initialize(registrationDTO);
		ProcessSpecDto processSpecDto = getProcessSpec(registrationDTO.getProcessId(), registrationDTO.getIdSchemaVersion());
		getScreens(processSpecDto.getScreens());
		TabPane tabPane = createTabPane(processSpecDto);

		for(UiScreenDTO screenDTO : orderedScreens.values()) {
			Map<String, List<UiFieldDTO>> screenFieldGroups = getFieldsBasedOnAlignmentGroup(screenDTO.getFields());

			List<String> labels = new ArrayList<>();
			getRegistrationDTOFromSession().getSelectedLanguagesByApplicant().forEach(langCode -> {
				labels.add(screenDTO.getLabel().get(langCode));
			});

			String tabNameInApplicationLanguage = screenDTO.getLabel().get(getRegistrationDTOFromSession().getSelectedLanguagesByApplicant().get(0));
			
			if(screenFieldGroups == null || screenFieldGroups.isEmpty())
				continue;
			
			Tab screenTab = new Tab();
			screenTab.setId(screenDTO.getName()+"_tab");
			screenTab.setText(tabNameInApplicationLanguage == null ?
					labels.get(0) : tabNameInApplicationLanguage);
			screenTab.setTooltip(new Tooltip(String.join(RegistrationConstants.SLASH, labels)));

			GridPane screenGridPane = getScreenGridPane(screenDTO.getName());
			screenGridPane.prefWidthProperty().bind(tabPane.widthProperty());
			screenGridPane.prefHeightProperty().bind(tabPane.heightProperty());

			int rowIndex = 0;
			GridPane gridPane = getScreenGroupGridPane(screenGridPane.getId()+"_col_1", screenGridPane);

			if(screenDTO.isPreRegFetchRequired()) {
				gridPane.add(getPreRegistrationFetchComponent(), 0, rowIndex++);
			}
			if(screenDTO.isAdditionalInfoRequestIdRequired()) {
				additionalInfoReqIdScreenOrder = screenDTO.getOrder();
				gridPane.add(getAdditionalInfoRequestIdComponent(), 0, rowIndex++);
			}

			for(Entry<String, List<UiFieldDTO>> groupEntry : screenFieldGroups.entrySet()) {
				FlowPane groupFlowPane = new FlowPane();
				groupFlowPane.prefWidthProperty().bind(gridPane.widthProperty());
				groupFlowPane.setHgap(24);
				groupFlowPane.setVgap(16);

				for(UiFieldDTO fieldDTO : groupEntry.getValue()) {
					try {
						FxControl fxControl = buildFxElement(fieldDTO);
						if(fxControl.getNode() instanceof GridPane) {
							((GridPane)fxControl.getNode()).prefWidthProperty().bind(groupFlowPane.widthProperty());
						}
						groupFlowPane.getChildren().add(fxControl.getNode());
					} catch (Exception exception){
						LOGGER.error("Failed to build control " + fieldDTO.getId(), exception);
					}
				}
				gridPane.add(groupFlowPane, 0, rowIndex++);
			}

			screenGridPane.setStyle("-fx-background-color: -mx-surface;"); // theme surface token
			screenGridPane.add(gridPane, 1, 1);
			final ScrollPane scrollPane = new ScrollPane(screenGridPane);
			scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
			scrollPane.setId("scrollPane");
			screenTab.setContent(scrollPane);
			tabPane.getTabs().add(screenTab);
		}

		//refresh to reflect the initial visibility configuration
		refreshFields();
		addPreviewAndAuthScreen(tabPane);
		buildStepRail(tabPane);
		RegistrationFormEvent.publish(RegistrationFormEvent.Type.OPENED, registrationDTO.getRegistrationId());
	}


	private void addPreviewAndAuthScreen(TabPane tabPane) throws Exception {
		List<String> previewLabels = new ArrayList<>();
		List<String> authLabels = new ArrayList<>();
		for (String langCode : getRegistrationDTOFromSession().getSelectedLanguagesByApplicant()) {
			previewLabels.add(ApplicationContext.getBundle(langCode, RegistrationConstants.LABELS)
					.getString(RegistrationConstants.previewHeader));
			authLabels.add(ApplicationContext.getBundle(langCode, RegistrationConstants.LABELS)
					.getString(RegistrationConstants.authentication));
		}
		
		String langCode = getRegistrationDTOFromSession().getSelectedLanguagesByApplicant().get(0);

		Tab previewScreen = new Tab();
		previewScreen.setId("PREVIEW");
		previewScreen.setText(ApplicationContext.getBundle(langCode, RegistrationConstants.LABELS)
				.getString(RegistrationConstants.previewHeader));
		previewScreen.setTooltip(new Tooltip(String.join(RegistrationConstants.SLASH, previewLabels)));
		tabPane.getTabs().add(previewScreen);

		Tab authScreen = new Tab();
		authScreen.setId("AUTH");
		authScreen.setText(ApplicationContext.getBundle(langCode, RegistrationConstants.LABELS)
				.getString(RegistrationConstants.authentication));
		authScreen.setTooltip(new Tooltip(String.join(RegistrationConstants.SLASH, authLabels)));
		tabPane.getTabs().add(authScreen);
	}

	private void loadPreviewOrAuthScreen(TabPane tabPane, Tab tab) {
		switch (tab.getId()) {
			case "PREVIEW":
				try {
					tabPane.getSelectionModel().select(tab);
					tab.setContent(getPreviewContent(tabPane));
				} catch (Exception exception) {
					LOGGER.error("Failed to load preview page!!, clearing registration data.");
					generateAlert(RegistrationConstants.ERROR, RegistrationUIConstants.getMessageLanguageSpecific(RegistrationUIConstants.UNABLE_LOAD_PREVIEW_PAGE));
				}
				break;

			case "AUTH":
				try {
					tabPane.getSelectionModel().select(tab);
					tab.setContent(loadAuthenticationPage(tabPane));
					authenticationController.initData(ProcessNames.PACKET.getType());
				} catch (Exception exception) {
					LOGGER.error("Failed to load auth page!!, clearing registration data.");
					generateAlert(RegistrationConstants.ERROR, RegistrationUIConstants.getMessageLanguageSpecific(RegistrationUIConstants.UNABLE_LOAD_APPROVAL_PAGE));
				}
				break;
		}
	}

	private Node getPreviewContent(TabPane tabPane) throws Exception {
		String content = registrationPreviewController.getPreviewContent();
		if(content != null) {
			final WebView webView = new WebView();
			webView.setId("webView");
			webView.prefWidthProperty().bind(tabPane.widthProperty());
			webView.prefHeightProperty().bind(tabPane.heightProperty());
			TemplateTheme.apply(webView.getEngine());
			webView.getEngine().loadContent(content);
			final GridPane gridPane = new GridPane();
			gridPane.prefWidthProperty().bind(tabPane.widthProperty());
			gridPane.prefHeightProperty().bind(tabPane.heightProperty());
			gridPane.setAlignment(Pos.TOP_LEFT);
			gridPane.getChildren().add(webView);
			return gridPane;
		}
		throw new RegBaseCheckedException("", "Failed to load preview screen");
	}

	private Node loadAuthenticationPage(TabPane tabPane) throws Exception {
		GridPane gridPane = (GridPane)BaseController.load(getClass().getResource(REG_AUTH_PAGE));
		gridPane.prefWidthProperty().bind(tabPane.widthProperty());
		gridPane.prefHeightProperty().bind(tabPane.heightProperty());

		Node node = gridPane.lookup("#backButton");
		if(node != null) {
			node.setVisible(false);
			node.setDisable(true);
		}

		node = gridPane.lookup("#operatorAuthContinue");
		if(node != null) {
			node.setVisible(false);
			node.setDisable(true);
		}
		return gridPane;
	}


	private FxControl buildFxElement(UiFieldDTO uiFieldDTO) throws Exception {
		LOGGER.info("Building fxControl for field : {}", uiFieldDTO.getId());

		FxControl fxControl = null;
		if (uiFieldDTO.getControlType() != null) {
			switch (uiFieldDTO.getControlType()) {
				case CONTROLTYPE_TEXTFIELD:
					fxControl = new TextFieldFxControl().build(uiFieldDTO);
					break;

				case CONTROLTYPE_BIOMETRICS:
					fxControl = new BiometricFxControl(/*getProofOfExceptionFields()*/).build(uiFieldDTO);
					break;

				case CONTROLTYPE_BUTTON:
					fxControl =  new ButtonFxControl().build(uiFieldDTO);
					break;

				case CONTROLTYPE_CHECKBOX:
					fxControl = new CheckBoxFxControl().build(uiFieldDTO);
					break;

				case CONTROLTYPE_DOB:
					fxControl =  new DOBFxControl().build(uiFieldDTO);
					break;

				case CONTROLTYPE_DOB_AGE:
					fxControl =  new DOBAgeFxControl().build(uiFieldDTO);
					break;

				case CONTROLTYPE_DOCUMENTS:
					fxControl =  new DocumentFxControl().build(uiFieldDTO);
					break;

				case CONTROLTYPE_DROPDOWN:
					fxControl = new DropDownFxControl().build(uiFieldDTO);
					break;
				case CONTROLTYPE_HTML:
					fxControl = new HtmlFxControl().build(uiFieldDTO);
					break;
			}
		}

		if(fxControl == null)
			throw  new Exception("Failed to build fxControl");

		fxControlMap.put(uiFieldDTO.getId(), fxControl);
		return fxControl;
	}

	public void refreshFields() {
		orderedScreens.values().forEach(screen -> { refreshScreenVisibility(screen.getName()); });
		if (stepErrorShown)
			revalidateCurrentStep();
		else
			showHideErrorNotification(null);
		RegistrationDTO registrationDTO = getRegistrationDTOFromSession();
		if (registrationDTO != null) {
			RegistrationFormEvent.publish(RegistrationFormEvent.Type.DATA_CHANGED, registrationDTO.getRegistrationId());
		}
	}

	/*public List<UiFieldDTO> getProofOfExceptionFields() {
		return fields.stream().filter(field ->
				field.getSubType().contains(RegistrationConstants.POE_DOCUMENT)).collect(Collectors.toList());
	}*/

	private FxControl getFxControl(String fieldId) {
		return GenericController.getFxControlMap().get(fieldId);
	}
	
	public Stage getKeyboardStage() {		
		return keyboardStage;
	}
	
	public void setKeyboardStage(Stage keyboardStage) {
		this.keyboardStage = keyboardStage;
	}

	public boolean isKeyboardVisible() {
		return keyboardVisible;
	}

	public void setKeyboardVisible(boolean keyboardVisible) {
		this.keyboardVisible = keyboardVisible;
	}

	public String getPreviousId() {
		return previousId;
	}

	public void setPreviousId(String previousId) {
		this.previousId = previousId;
	}
	
	public String getCurrentScreenName() {
		TabPane tabPane = (TabPane) anchorPane.lookup(HASH + getRegistrationDTOFromSession().getRegistrationId());
		return tabPane.getSelectionModel().getSelectedItem().getId().replace("_tab", EMPTY);
	}
}