package io.mosip.registration.event;

import org.springframework.context.ApplicationEvent;

import io.mosip.kernel.core.logger.spi.Logger;
import io.mosip.registration.config.AppConfig;
import io.mosip.registration.controller.ClientApplication;

/**
 * Lifecycle notification of the dynamic registration form (new registration, update, lost, correction).
 * <p>
 * The form only announces what happened; it does not know who listens. Listeners (for example the applicant
 * display) read whatever they need themselves, so the event carries no form data. Events are published on the
 * JavaFX application thread and delivered synchronously; {@link #publish(Type, String)} never lets a listener
 * failure reach the form.
 */
public class RegistrationFormEvent extends ApplicationEvent {

	private static final long serialVersionUID = 1L;

	private static final Logger LOGGER = AppConfig.getLogger(RegistrationFormEvent.class);

	public enum Type {
		/** the form for a registration has been built and is shown */
		OPENED,
		/** the operator moved to another step (or a step change was refused and the selection restored) */
		STEP_CHANGED,
		/** a value, a document, a biometric capture or a field's visibility may have changed */
		DATA_CHANGED,
		/** the packet was created and the acknowledgement is shown */
		COMPLETED,
		/** the registration data was discarded (cancel, home, logout, session timeout, after completion) */
		CLOSED
	}

	private final Type type;
	private final String registrationId;

	public RegistrationFormEvent(Object source, Type type, String registrationId) {
		super(source);
		this.type = type;
		this.registrationId = registrationId;
	}

	public Type getType() {
		return type;
	}

	/** id of the registration the event is about; may be null for {@link Type#CLOSED} */
	public String getRegistrationId() {
		return registrationId;
	}

	/**
	 * Publishes an event to the application context. Safe to call from anywhere in the form: does nothing before
	 * the context exists and swallows (logs) any listener failure.
	 */
	public static void publish(Type type, String registrationId) {
		try {
			org.springframework.context.ApplicationContext context = ClientApplication.getApplicationContext();
			if (context != null) {
				context.publishEvent(new RegistrationFormEvent(RegistrationFormEvent.class, type, registrationId));
			}
		} catch (Throwable throwable) {
			LOGGER.error("Registration form event {} could not be delivered", type, throwable);
		}
	}

	@Override
	public String toString() {
		return "RegistrationFormEvent{" + type + "}";
	}
}
