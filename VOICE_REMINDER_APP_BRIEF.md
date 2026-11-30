# Voice Reminder --- Product & Engineering Brief for Claude Code

> **Purpose:** Use this document as the starting brief for planning a
> new Android application.\
> **Working name:** Voice Reminder (name is temporary; do not spend time
> on branding yet).\
> **Primary goal:** A user speaks one natural sentence describing
> **what** to remember and **when**. The app extracts the reminder title
> and date/time, schedules an Android alarm, and at the scheduled time
> either speaks the reminder title aloud or plays the normal alarm
> ringtone.

------------------------------------------------------------------------

## 1. Instructions to Claude Code

You are acting as the senior Android engineer and technical planner for
this project.

**Do not start implementing immediately.** First:

1.  Inspect this brief carefully.
2.  Inspect the reference repositories listed in Section 12. Read their
    README, license, architecture documentation, and the relevant alarm,
    speech, and playback source files.
3.  Compare the reference implementations with this product's
    requirements. Do not assume their README claims are fully
    implemented; verify the actual code.
4.  Recommend a maintainable architecture and explain important
    Android-version constraints.
5.  Identify uncertainties, risks, permissions, and decisions that need
    user input.
6.  Produce a phased implementation plan with file/package structure,
    data model, dependencies, and test plan.
7.  **Stop and ask for approval before changing or generating project
    code.**

When implementation is approved, work in small, buildable increments.
Run available tests and build checks after each meaningful change. Do
not replace working code or upgrade Gradle/AGP/dependencies without
explaining why.

Do not copy another app's branding, name, icon, screenshots, or
proprietary assets. Treat reference projects as learning material unless
code reuse is explicitly approved and license obligations are
understood.

------------------------------------------------------------------------

## 2. Product vision

A minimal, voice-first reminder and alarm app.

The user should be able to:

1.  Tap a microphone button on the Android home screen widget (or the
    app's main screen).
2.  See a simple voice-input screen with a large microphone in the
    centre.
3.  Speak a sentence such as:
    -   "Remind me at 8 PM to take my protein shake."
    -   "Tomorrow at 9 in the morning, remind me to attend the project
        meeting."
    -   "In 30 minutes, remind me to switch off the washing machine."
4.  Have the app extract:
    -   **Title / what:** `Take my protein shake`
    -   **Date and time / when:** the correct future local date and time
5.  Review the extracted title and scheduled time before saving.
6.  Choose whether this reminder should:
    -   **Speak the reminder title as the alarm sound**, or
    -   **Play the phone's selected/default alarm ringtone**.
7.  Save the reminder and see it in the alarm/reminder list.

At the scheduled time, the phone should produce an audible alarm even if
the app UI is not open and the phone screen is locked, subject to
Android and device-manufacturer restrictions.

### Core product principle

The app is not merely a voice recorder and not merely a notification
reader. It must understand **both the task and its scheduled time** from
one spoken command, then create a real scheduled alarm.

------------------------------------------------------------------------

## 3. UX and screens

Keep the first version deliberately simple. Avoid unnecessary
dashboards, accounts, ads, social features, and complicated onboarding.

### 3.1 Android home-screen widget

Create a real Android home-screen widget with:

-   A prominent microphone icon/button.
-   A short label such as "Add reminder" (if space allows).
-   Tapping it opens the app directly into the voice-input screen.
-   The widget must not attempt to record audio directly from the
    background. It should launch the app/activity, where the user
    explicitly starts speech recognition.
-   Provide a sensible fallback if the launcher does not support or
    resize widgets as expected.

Also provide a microphone button inside the app's main screen, so the
feature remains discoverable without the widget.

### 3.2 Main / alarm-list screen

Show:

-   App name and a clear list of upcoming reminders.
-   Each reminder's title, date and time.
-   A visual indication of whether it uses spoken-title alarm or default
    ringtone.
-   Enable/disable switch per reminder.
-   Actions to edit, delete, or open reminder details.
-   A prominent microphone action to create a reminder.
-   A useful empty state when there are no reminders.

Keep the layout clean and usable on small Android screens. Use
accessible touch targets and support light/dark theme if
straightforward.

### 3.3 Voice-input screen

The screen opened by the widget or microphone action should contain:

-   One large microphone control in the centre.
-   Clear listening / processing / success / error states.
-   A short instruction and example command.
-   A cancel/back action.
-   A visible transcript after recognition, where practical.

Flow:

1.  User taps the microphone.
2.  App requests microphone permission if needed, with a clear
    explanation.
3.  App starts speech recognition.
4.  User speaks one sentence.
5.  App displays the recognized sentence and extracts title + date/time.
6.  App navigates to a confirmation/edit screen.

Do not leave the microphone listening indefinitely. Handle no speech,
recognition errors, permission denial, and unavailable
speech-recognition service gracefully.

### 3.4 Confirmation / review screen

Before saving, show two clearly editable fields:

-   **Reminder:** extracted title.
-   **Date and time:** extracted local date/time.

Also show the alarm sound choice:

-   Toggle: **Speak reminder title as alarm sound**.
-   When ON: use Android TextToSpeech to speak the reminder title when
    the alarm rings.
-   When OFF: play the selected/default Android alarm ringtone.

The user can correct the title or time before saving. The toggle should
be available as a global default in Settings, but each saved reminder
should store its own selected sound mode so later global setting changes
do not unexpectedly alter existing reminders.

If the parser is uncertain, the app must ask the user to clarify or
edit. Never silently schedule a guessed time.

### 3.5 Alarm ringing screen

When the alarm triggers:

-   Show a full-screen alarm UI where Android permits it, including
    while the screen is locked.
-   Display the reminder title and scheduled time.
-   Provide clear **Dismiss** and **Snooze** actions.
-   If spoken-title mode is enabled, speak the reminder title
    repeatedly.
-   Default behaviour: repeat the title for up to **5 minutes**,
    stopping immediately if the user dismisses or snoozes. Make this
    duration configurable later.
-   If ringtone mode is enabled, play the chosen/default alarm sound
    with appropriate looping and stop behaviour.
-   Do not play both TTS and ringtone unless the user explicitly chooses
    a future combined mode.
-   If TTS is unavailable or fails, use a safe fallback (e.g. default
    alarm tone) rather than leaving the alarm silent.
-   Respect alarm volume and audio focus appropriately. Do not
    unexpectedly route private reminder content to a Bluetooth device
    without considering the user's audio-routing settings.

**Important:** A notification alone is not sufficient for this
requirement. Implement and test actual audible alarm playback and the
lock-screen experience.

### 3.6 Basic Settings screen

Initial settings should be limited to:

-   Default alarm sound mode: spoken title / default ringtone.
-   Default ringtone selection (use Android system ringtone picker where
    appropriate).
-   TTS language/voice selection where supported by the installed
    engine.
-   Speech rate (normal / slower / faster, or a simple slider).
-   Default snooze duration (e.g. 5 or 10 minutes).
-   Default spoken-alarm duration (initially 5 minutes).
-   Optional vibration.
-   Permission and reliability status: microphone, notifications, exact
    alarms, and any required alarm access.
-   A short explanation of battery optimization / manufacturer
    restrictions when relevant.

Do not add cloud sync, accounts, analytics, advertisements,
subscriptions, or AI chat in the MVP.

------------------------------------------------------------------------

## 4. Speech recognition and date/time extraction

This is a critical part of the product.

### 4.1 Inputs and outputs

Input is one recognized natural-language sentence.

The parser must produce a structured result similar to:

``` json
{
  "title": "Take my protein shake",
  "scheduledAt": "2026-11-18T20:00:00",
  "timeZone": "Asia/Kolkata",
  "soundMode": "SPEAK_TITLE",
  "confidence": 0.96
}
```

The date/time above is only an example. Store actual dates as a proper
timestamp/Instant plus the relevant timezone information; do not persist
an ISO string as the only scheduling representation.

### 4.2 Example commands to support

Start with common, predictable English commands:

-   "Remind me at 8 PM to take my protein shake."
-   "Tomorrow at 9 AM, remind me to attend the project meeting."
-   "In 30 minutes, remind me to switch off the washing machine."
-   "Remind me to call Rahul at 6:15 this evening."
-   "At 7 tomorrow morning, remind me to go for a walk."

The parser should handle:

-   12-hour and 24-hour time.
-   AM/PM.
-   "today", "tomorrow", "tonight", "this evening", "this afternoon".
-   Relative durations such as "in 10 minutes" and "in 2 hours".
-   Dates and weekdays where practical.
-   Natural variations in word order.

### 4.3 Parsing safety rules

-   If no time/date is detected, do not create an alarm. Ask the user to
    provide a time.
-   If the time is ambiguous (e.g. "at 7" with no context), ask AM or PM
    rather than guessing.
-   If the parsed time is in the past, ask whether the user meant the
    next day or a different time.
-   If the sentence contains multiple possible times, ask the user to
    confirm.
-   Always show a confirmation screen before scheduling.
-   Keep the recognized transcript available so the user can correct a
    bad transcription.
-   Handle locale and timezone correctly, including daylight-saving
    changes where applicable.
-   English is the MVP language. Keep the design localization-ready;
    Hindi support is a planned next step.

### 4.4 Recognition vs parsing

Keep speech recognition and date/time parsing as separate components.

-   Speech recognition converts audio to text.
-   A parser extracts the title and scheduled date/time from that text.
-   The UI lets the user correct the result.

Prefer an offline/local-first approach where practical. Android's
`SpeechRecognizer` may depend on the device's installed recognition
service and may use network processing. Offline availability is not
guaranteed on every phone. Do not claim that recognition is fully
offline unless it is actually implemented and tested on the target
device.

For the first version, Claude should compare: 1. Android platform speech
recognition (simple integration, device/service dependent). 2. An
offline speech-recognition library such as Vosk (larger app/model and
language trade-offs).

For date/time parsing, first evaluate a deterministic local parser for
the supported command patterns. An optional LLM/cloud parser must not be
required for basic reminder creation. If any cloud parser is proposed,
explain privacy, cost, connectivity, and failure behaviour before
implementation.

------------------------------------------------------------------------

## 5. Alarm scheduling and playback requirements

Use Android's supported alarm APIs rather than a continuously running
timer or background polling.

Evaluate `AlarmManager` exact-alarm APIs for user-requested reminder
times. Check Android-version requirements and permission availability
before scheduling. Prefer alarm-clock semantics where appropriate for a
user-facing alarm.

Requirements:

-   Alarms must fire when the app process is not open.
-   Handle device sleep/doze correctly using supported APIs.
-   Handle exact-alarm permission denial and revocation gracefully.
-   Restore scheduled alarms after device reboot.
-   Reconcile alarms after time/timezone changes where necessary.
-   Cancel or replace scheduled alarms when a reminder is edited,
    disabled, or deleted.
-   Avoid duplicate alarms after rescheduling or reboot.
-   Persist reminders locally before scheduling them.
-   Use stable reminder IDs and unique `PendingIntent` identities.
-   Use a foreground playback service when required for reliable ongoing
    alarm audio, with the correct foreground-service type and
    notification.
-   Stop TTS/audio and release resources on dismiss, snooze, timeout, or
    failure.
-   Use audio focus and the appropriate alarm audio attributes/stream.
-   Do not request battery-optimization exemption automatically. Explain
    any device-specific guidance and only direct the user to settings
    when necessary.

### TTS playback mode

-   Initialize Android `TextToSpeech` safely.
-   Check initialization and language availability.
-   Speak the saved reminder title (optionally prefixed with a short
    phrase such as "Reminder:").
-   Repeat with a short configurable pause, for no more than the
    configured maximum duration (5 minutes by default).
-   Stop immediately on Dismiss or Snooze.
-   Handle TTS engine absence, unsupported language, and synthesis
    errors with a fallback alarm tone.
-   Do not repeatedly initialize TTS for every loop iteration if a
    single managed TTS instance can be reused safely.

### Default ringtone mode

-   Let the user choose a system alarm ringtone or use the system
    default.
-   Store the chosen URI safely and handle a missing/unavailable URI.
-   Loop playback until Dismiss, Snooze, or the configured timeout.
-   Provide a fallback if the selected ringtone is no longer accessible.

------------------------------------------------------------------------

## 6. Data and local storage

Use a local persistence layer (Room is a reasonable default; Claude
should justify the final choice).

A reminder record should include at least:

-   `id`
-   `title`
-   `scheduledAt` (stored as a robust timestamp, not a formatted display
    string)
-   `timeZoneId` or equivalent scheduling context where needed
-   `enabled`
-   `soundMode` (`SPEAK_TITLE` or `DEFAULT_RINGTONE`)
-   `ringtoneUri` (nullable)
-   `repeatRule` (optional in MVP; one-time alarms first)
-   `createdAt`
-   `updatedAt`
-   `snoozeDurationMinutes`
-   `spokenAlarmDurationSeconds`

Persist user settings separately, e.g. with DataStore.

All reminder data should remain on-device in the MVP. Do not send
reminder titles or voice transcripts to a server.

------------------------------------------------------------------------

## 7. Proposed technical direction

Preferred initial stack (Claude should inspect current stable
compatibility before selecting versions):

-   **Language:** Kotlin.
-   **UI:** Jetpack Compose + Material 3.
-   **Architecture:** MVVM or a small, pragmatic clean architecture.
    Avoid excessive abstraction.
-   **Persistence:** Room for reminders; DataStore for settings.
-   **Scheduling:** AlarmManager with exact-alarm handling.
-   **Speech input:** Android SpeechRecognizer initially, behind an
    interface so it can be replaced with an offline engine.
-   **Speech output:** Android TextToSpeech.
-   **Playback:** Android audio APIs / Media3 if needed; choose the
    simplest reliable solution.
-   **Background work:** BroadcastReceiver for alarm delivery;
    foreground service for ongoing playback where required.
-   **Home-screen widget:** Android App Widget / RemoteViews or an
    appropriate supported widget implementation. Verify the best
    approach for Compose and the selected Android versions.
-   **Testing:** Unit tests for parsing and scheduling logic, plus
    real-device manual tests for alarm delivery and audio.

Target a sensible Android version range after reviewing dependencies and
device compatibility. Do not choose a high minimum SDK without a clear
reason. Do not assume emulator tests are sufficient for lock-screen and
OEM battery behaviour.

------------------------------------------------------------------------

## 8. MVP scope and non-goals

### MVP --- build these first

1.  Main screen with upcoming alarm list.
2.  Home-screen microphone widget.
3.  Voice-input screen with a large central microphone.
4.  Speech-to-text.
5.  Local extraction of reminder title and date/time.
6.  Confirmation/edit screen.
7.  Per-reminder choice: spoken title or default ringtone.
8.  Exact alarm scheduling.
9.  Audible alarm on a locked screen where Android permits.
10. Dismiss and snooze.
11. Reboot/time-change rescheduling.
12. Basic settings and permission guidance.

### Explicitly out of scope for MVP

-   User accounts and cloud sync.
-   Social features and sharing.
-   Ads and subscriptions.
-   Calendar/email integrations.
-   Chatbot or general-purpose AI assistant.
-   Complex recurring schedules (design the data model so these can be
    added later).
-   Wear OS.
-   Multiple profiles.
-   Analytics or tracking.
-   A backend server.

Do not add features just because they appear in reference projects.

------------------------------------------------------------------------

## 9. Reliability, privacy, and permissions

The app must request only permissions needed for its features, at the
moment they are needed, with clear explanations.

Evaluate the following based on target SDK and implementation:

-   `RECORD_AUDIO` for microphone input.
-   `POST_NOTIFICATIONS` on Android versions that require it.
-   Exact-alarm access (`SCHEDULE_EXACT_ALARM` or another appropriate
    permitted route) for precise user-scheduled alarms.
-   `RECEIVE_BOOT_COMPLETED` to restore alarms after reboot.
-   Foreground-service permissions and service type for ongoing alarm
    playback.
-   Full-screen intent access only if the app qualifies and the feature
    is permitted on the target Android version.
-   `VIBRATE` if vibration is offered.

Important constraints:

-   Android restrictions and manufacturer battery management can affect
    background delivery. Never promise 100% reliability across all
    devices.
-   Full-screen alarm UI behaviour is controlled by Android version,
    permissions, notification channel settings, and policy.
-   Test on a real Android phone, including screen locked and app
    process not visible.
-   Do not silently bypass user privacy or permission settings.
-   Do not record continuously. The microphone is active only after the
    user taps the microphone and only for the active recognition
    session.
-   Do not retain raw audio unless a future feature explicitly requires
    it and the user consents.
-   Keep reminder content local by default.

------------------------------------------------------------------------

## 10. Acceptance criteria / definition of done

The MVP is not complete until the following scenarios work on a real
phone:

### Voice creation

-   [ ] Tapping the home-screen widget opens the voice-input screen.
-   [ ] Tapping the in-app microphone starts recognition.
-   [ ] "Remind me at 8 PM to take my protein shake" extracts the
    correct title and time.
-   [ ] "Tomorrow at 9 AM, remind me to attend the project meeting"
    extracts the correct date, time and title.
-   [ ] "In 30 minutes, remind me to switch off the washing machine"
    extracts the correct relative time.
-   [ ] Missing or ambiguous time causes a clarification, not a guessed
    alarm.
-   [ ] User can edit title and date/time before saving.
-   [ ] The selected sound mode is saved with the reminder.

### Alarm delivery

-   [ ] A reminder fires at the requested time with the screen on.
-   [ ] A reminder fires with the screen off and phone locked.
-   [ ] It works when the app UI is closed / process is not visible.
-   [ ] Spoken-title mode speaks the actual reminder title.
-   [ ] Spoken-title mode repeats and stops within the configured
    duration.
-   [ ] Dismiss stops playback immediately.
-   [ ] Snooze stops the current alarm and schedules the next one.
-   [ ] Default-ringtone mode plays the selected/default alarm sound,
    not TTS.
-   [ ] TTS failure falls back safely to an audible alarm.
-   [ ] Editing, disabling and deleting a reminder update/cancel its
    scheduled alarm.
-   [ ] Reboot restores future reminders without duplicates.
-   [ ] Time/timezone changes are handled correctly.
-   [ ] Permission denial is explained and does not cause silent
    failure.

### Quality

-   [ ] Parser unit tests cover supported time expressions and ambiguous
    inputs.
-   [ ] Scheduling logic has unit tests where practical.
-   [ ] No reminder title or transcript is sent to a backend.
-   [ ] No ads, tracking, or account requirement.
-   [ ] App builds successfully from a clean checkout.

------------------------------------------------------------------------

## 11. Suggested implementation phases

Claude should refine this plan after inspecting the references.

### Phase 0 --- Discovery and planning (no code changes)

-   Inspect references and licenses.
-   Check current Android platform requirements.
-   Recommend architecture, dependencies, package structure, and test
    strategy.
-   Identify unresolved product decisions.
-   Present plan and wait for approval.

### Phase 1 --- Project foundation

-   Create new Kotlin Android project.
-   Configure Compose, navigation, Room, DataStore and app theme.
-   Build the main alarm list and settings skeleton.
-   Add reminder data model and persistence.

### Phase 2 --- Voice creation

-   Add home-screen microphone widget.
-   Add voice-input screen.
-   Add speech recognition abstraction.
-   Implement local date/time + title parser.
-   Add confirmation/edit screen.
-   Unit-test parser thoroughly.

### Phase 3 --- Alarm scheduling

-   Implement AlarmManager scheduling and cancellation.
-   Implement alarm receiver and alarm UI.
-   Add TTS title playback and default ringtone playback.
-   Add repeat, timeout, dismiss and snooze.
-   Handle exact-alarm permissions.

### Phase 4 --- Reliability

-   Reboot/time/timezone handling.
-   Full-screen/lock-screen behaviour.
-   Foreground playback lifecycle.
-   Audio focus, volume and fallback behaviour.
-   Real-device testing and battery/OEM guidance.

### Phase 5 --- Polish

-   Improve UI, accessibility and empty/error states.
-   Add Hindi localization and investigate Hindi speech recognition.
-   Add recurrence only after one-time alarms are reliable.
-   Prepare release build and privacy documentation.

------------------------------------------------------------------------

## 12. Open-source reference projects

These are **reference projects, not instructions to blindly fork or copy
them**. Inspect the current source and license before reusing any code.

### A. SpeakAlert --- best reference for spoken reminder playback and alarm reliability

Repository: https://github.com/ghostgramlabs/SpeakAlert

-   Kotlin and Jetpack Compose.
-   Room, DataStore, AlarmManager, WorkManager and Media3 are documented
    in its project structure.
-   Text-to-speech and recorded reminder playback.
-   Full-screen alarm UI with Done, Silence and Snooze.
-   Exact alarms, reboot rescheduling, missed-reminder handling.
-   Apache License 2.0 according to its repository.

**Study:** alarm scheduling, receiver, playback service, TTS lifecycle,
full-screen alarm UI, reboot handling, persistence and reliability test
plan.

### B. VoiceBell --- reference for offline voice-command architecture

Repository: https://github.com/dz0nni/voicebell

-   Kotlin and Jetpack Compose.
-   Vosk-based offline speech recognition is documented.
-   Voice commands for setting alarms and timers.
-   AlarmManager, Room and MVI/Clean Architecture are documented.
-   GPL-3.0 license.
-   Repository currently warns that it is in active/early development
    and some features may not work as expected.

**Study:** speech recognition integration, voice-command parsing,
microphone UI and offline model trade-offs. Do not assume its alarm
functionality is production-ready.

### C. reReminder --- reference for recurring alarms and TTS

Repository: https://github.com/ProfessorQuantumUniverse/reReminder

-   Kotlin and Jetpack Compose.
-   Exact AlarmManager scheduling.
-   Text-to-speech and recurring reminders.
-   GPL-3.0 license.

**Study:** recurrence model, scheduling and TTS patterns. Verify
implementation and tests in source.

### D. OpenAlarm --- another alarm-app reference

Repository: https://github.com/laurik-de/openalarm

-   Open-source Android alarm project.
-   Apache License 2.0 according to its repository.
-   Its roadmap mentions custom TTS alarm support; verify what is
    implemented versus planned.

**Study:** alarm UI and alarm-management patterns.

### License warning

-   Apache-2.0 and GPL-3.0 have different obligations.
-   If code from a GPL-3.0 project is incorporated into a derivative
    distributed application, GPL obligations may apply to the combined
    derivative work.
-   Do not copy code across projects until the license implications have
    been reviewed.
-   Prefer learning from architecture and implementing independently. If
    reusing Apache-2.0 code, preserve required copyright and license
    notices.
-   Give this app its own package/application ID, name, icon and visual
    identity.

------------------------------------------------------------------------

## 13. Official Android documentation to consult

-   Alarm scheduling:
    https://developer.android.com/develop/background-work/services/alarms
-   AlarmManager API:
    https://developer.android.com/reference/android/app/AlarmManager
-   Android notifications:
    https://developer.android.com/develop/ui/views/notifications
-   TextToSpeech API:
    https://developer.android.com/reference/android/speech/tts/TextToSpeech
-   SpeechRecognizer API:
    https://developer.android.com/reference/android/speech/SpeechRecognizer
-   App widgets:
    https://developer.android.com/develop/ui/views/appwidgets/overview

Use current documentation for the selected compile/target SDK. Android
permissions and background-execution rules change over time.

------------------------------------------------------------------------

## 14. First response expected from Claude Code

After reading this file and inspecting the reference repositories,
respond with:

1.  Your understanding of the product in your own words.
2.  A comparison of the reference projects and which source areas are
    most useful.
3.  A recommended architecture and package/module structure.
4.  A proposed reminder data model.
5.  A voice-to-title-and-time parsing strategy, including ambiguous-time
    handling.
6.  A reliable alarm/TTS/ringtone playback design.
7.  Android permissions and version-specific risks.
8.  A phased implementation plan.
9.  A list of questions that genuinely need the user's decision.

**Do not create, modify, or delete project files yet. Wait for explicit
approval of the plan.**

------------------------------------------------------------------------

## Product success statement

A user should be able to tap one microphone button, say **"Tomorrow at 8
AM, remind me to take my protein shake"**, confirm the extracted title
and time, and put the phone away.

At 8 AM, the phone should reliably alert them. If they selected
spoken-title mode, it should say **"Take my protein shake"** repeatedly
until dismissed or the configured speaking duration expires. If they
selected ringtone mode, it should play the normal alarm sound instead.

The experience should feel fast, private, understandable, and
dependable.
