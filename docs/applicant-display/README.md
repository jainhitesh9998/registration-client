# Applicant display (second screen)

A read-only view for the applicant on a second monitor. It shows the registration form as the operator
fills it in, so the applicant can check their details and say if anything is wrong before the packet is
created. It is **off by default**.

## What the applicant sees

| Moment | Applicant screen |
| --- | --- |
| No registration in progress (login, home, other screens) | Welcome page |
| A form step (consent, demographics, documents, biometrics, ...) | The same step as the operator: step list, step title, and that step's fields grouped exactly like the form, with labels and values in every language the applicant chose. The field being typed is outlined ("Being entered") and kept in view; a value that just changed flashes briefly |
| Preview | "Review all your details": every step's fields, in every chosen language |
| Operator authentication (and supervisor authentication after exceptions) | The same review, under an "Almost done" banner. The operator's sign-off is not a step of the applicant's and its screen is never shown |
| Packet created | "Registration submitted" with the application ID, then the welcome page after a configurable time, or as soon as the next registration starts |
| Cancel, Home, logout, session timeout | Welcome page immediately |

Field by field:

* **Text, dropdowns, buttons**: the recorded value in each language, tagged with the language's own name
  (the same tag the form uses). Fields the operator has not filled say "Not entered yet".
* **Date of birth**: the date and the age.
* **Checkbox**: Yes / No.
* **Documents**: the document type name, the reference number and "Scanned" (never the document image).
* **Biometrics**: per hand / eyes / face, each finger or eye as captured (✓), marked as an exception (✕,
  listed underneath) or still to do; the exception photo when one is required. The captured face photo can
  be shown; fingerprint and iris images never are.
* **Consent text**: the consent the applicant is agreeing to (it is the one part they need to read).

The applicant can scroll (mouse wheel, trackpad, touch); clicks, taps and keys do nothing.

## Following the UI spec

Nothing about the layout is hard-coded. Steps, their order and titles, the fields of each step, their
order, alignment groups, labels per language and the required mark come from the same process / UI spec
the operator's form is built from. A field appears only while it is visible on the operator's form (the
spec's visibility rules, update-UIN field selection), so any spec, or any variation of one, is reflected
as the operator sees it. Values are the ones the form has recorded in the registration, i.e. what goes in
the packet; the operator's form still does all validation.

## Settings

Client configuration (synced global parameters, or a local override from Settings > Global Config). A
JVM system property of the same name works as a fallback. Read again on every form event, so a change
applies from the next registration.

| Key | Default | |
| --- | --- | --- |
| `mosip.registration.applicant.display.enabled` | `false` | Switches the feature on |
| `mosip.registration.applicant.display.screen` | `auto` | `auto` = the first screen not holding the operator's window, or a 1-based screen number |
| `mosip.registration.applicant.display.window.fallback` | `false` | With a single screen, show the view as a normal window (testing); otherwise nothing is shown |
| `mosip.registration.applicant.display.photo.enabled` | `true` | Show the captured face photo |
| `mosip.registration.applicant.display.hidden.fields` | (empty) | Comma separated field ids never shown to the applicant |
| `mosip.registration.applicant.display.completed.seconds` | `20` | How long "Registration submitted" stays (3 to 600) |

The window covers the chosen screen without a title bar, follows monitors being connected or removed, and
never keeps the keyboard focus (the operator keeps typing).

## Languages

The applicant screen is in the **applicant's** languages, in the order they chose them (the first one leads;
the others follow on muted lines), whatever language the operator's screens are in:

* Field labels, step names, the process name and the recorded values come from the UI spec and master data,
  so they are in every language the spec and the data have.
* The display's own texts (headings, hints, Yes / No, statuses, finger / eye / face names, "Step n of m") are
  the `applicantDisplay.*` keys of the feature's own bundle,
  [`applicantdisplay_<lang>.properties`](../../registration/registration-client/src/main/resources/), with
  English, French, Arabic, Sinhala and Tamil included (the non-English ones need a native speaker's review).
  A country can override any key, or add a language, in its `labels_<lang>.properties`; a language with
  neither falls back to English.
* Right-to-left languages (Arabic) lay the screen out right to left. Every line takes the direction of its own
  script, so an English line on an Arabic screen keeps its punctuation, and right-to-left text mixing words and
  numbers ("الخطوة 2 من 5", "العمر: 36") keeps its spaces.

Note that the client itself (the operator's screens) ships with English, French and Arabic label bundles only;
a Sinhala or Tamil deployment supplies its own `labels_si` / `messages_si` (and `_ta`). The applicant screen does
not depend on those.

## Security and privacy

* Drawn from the registration's own data, not copied from the operator's screen: passwords, the operator's
  authentication, other applicants' records and the operator's other screens can never appear.
* One registration at a time, and only while it is the one in the operator's session. Besides the explicit
  "closed" event, a check every second returns the screen to the welcome page if the session no longer holds
  that registration (cancel, home, logout, session timeout), so a missed event cannot leave data on screen.
* After submission only the application ID is shown, and it is cleared as soon as another registration starts.
* Fingerprint, iris, exception-photo and document images are never shown; the face photo can be switched off;
  any field can be hidden by configuration.
* Read-only: input other than scrolling is ignored, and the window hands the focus back to the operator.

## Design and coupling

```
form (GenericController, controls, BaseController, PacketHandlerController)
   │  publishes RegistrationFormEvent: OPENED, STEP_CHANGED, DATA_CHANGED, COMPLETED, CLOSED
   ▼
applicantdisplay/ApplicantDisplayService      listens; on/off, welcome / form / submitted, session check
   ├─ ApplicantFormReader      the only class that knows the form: reads spec, visibility and recorded values
   │                           into an immutable ApplicantFormSnapshot
   ├─ ApplicantDisplayView     draws a snapshot (knows nothing of the form)
   └─ ApplicantDisplayWindow   the stage on the second screen, read-only, focus hand-back, screen changes
```

* The form only publishes `io.mosip.registration.event.RegistrationFormEvent` (a few one-line calls) and does
  not know who listens. Deleting the `applicantdisplay` package leaves the form working unchanged.
* Listener failures are caught and logged; the second screen can never disturb a registration.
* With the feature off nothing is created.

Files: [`applicantdisplay/`](../../registration/registration-client/src/main/java/io/mosip/registration/applicantdisplay),
[`RegistrationFormEvent`](../../registration/registration-client/src/main/java/io/mosip/registration/event/RegistrationFormEvent.java),
[`applicant-display.css`](../../registration/registration-client/src/main/resources/applicant-display.css).

## Screenshots

Applicant screen at 1280x800 with three data-entry languages (English, Sinhala, Tamil); the exception case
is from an English registration.

| | |
| --- | --- |
| Welcome | ![](screenshots/01-welcome.png) |
| Consent | ![](screenshots/02-consent.png) |
| Operator's form | ![](screenshots/03a-operator-demographics.png) |
| The same step for the applicant | ![](screenshots/03b-applicant-demographics.png) |
| Field being typed | ![](screenshots/04-being-entered.png) |
| Documents (just scanned: highlighted) | ![](screenshots/05-documents.png) |
| Biometrics with two exceptions, exception photo pending | ![](screenshots/06-biometrics-exceptions.png) |
| Review (preview) | ![](screenshots/07-review.png) |
| Operator confirming | ![](screenshots/08-confirming.png) |
| Submitted | ![](screenshots/09-submitted.png) |

## Verified

On macOS against the offline test data, with the view as a window (no physical second monitor yet):

* New registration in English; English + Sinhala + Tamil; Sinhala first (operator screens in English);
  Arabic first (right to left) — packets created.
* Update UIN (only the selected field groups appear), Lost UIN, Biometric correction.
* Biometric exceptions with exception photo and supervisor authentication — packet created.
* Cancel mid-way, logout mid-way, session idle timeout mid-way: back to the welcome page at once.
* "Submitted" page: cleared by its timer and when the next registration starts.
* Field focus tracking, scrolling, the operator's authentication not shown.
* The full scripted regression (registration, approval, re-registration, upload, dashboard, update, lost,
  correction, settings, onboarding) from a fresh database, with the feature on and off: identical outcome
  (packets created and approved, re-registration pushed; the same known harness timing stalls in both runs),
  no applicant-display errors.
* Feature off: no window, form unchanged. Unit tests cover the settings and texts.

Still to check on the target setup: Windows with a physical second monitor (placement, monitor
plugged in / removed while running, focus staying with the operator, touch input ignored).
