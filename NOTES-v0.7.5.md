# SourceBots 0.7.5 (versionCode 15) — What works and what's not yet — UNTESTED on a device

## What this release is
A feature list only. No new actions were added. The in-app page **More → What works and what's not yet** lists research-assistant capabilities on this tablet, mapped to the Android tool each one uses, as **built**, **doable later**, or **declined**.

The same list is in this file. The short "Not yet" summary on the Bots screen and in Settings points at the full page.

The secure-window screenshot check in the Helper bubble is unchanged.

## The list

What works and what's not yet

This page lists research-assistant capabilities on this tablet, mapped to the Android tool each one uses.

Built is in the app today. Doable later could be added with Android's own tools (or a network API you would have to allow). Declined will not be added.

SourceBots 0.7.5. Nothing on this list has been tried on a real tablet in this version.

Built
In this app today. Some of these have only been checked with computer tests, not yet on a tablet.

• Chat with a bot you created. Each bot keeps its own look, instructions, history and tasks on this tablet. Android: app-private storage (no special permission)

• Online and on-tablet brains. Free online models first, the tablet as a fallback, or tablet-only. Paid models only if you allow them. Android: INTERNET (HttpURLConnection); local HTTP to the tablet brain

• Voice call (Open dialogue). A live spoken conversation that can continue in other apps. You can talk over it. It never runs actions. Android: SpeechRecognizer, RecognizerIntent, RECORD_AUDIO, FOREGROUND_SERVICE_MICROPHONE, TextToSpeech

• Voice input in a chat or the Helper bubble. The microphone button in a chat, and Ask in the Helper bubble, turn your speech into text. Android: SpeechRecognizer, RECORD_AUDIO

• Spoken replies. A bot can talk in a voice, pitch and speed you pick, including in Open dialogue and the Helper bubble. Android: TextToSpeech

• Share text in from another app. After the lock, the text waits as a draft in a bot you pick. Nothing is sent until you tap SEND. Android: Intent.ACTION_SEND (text/*)

• Share a file, invoice or clip out. Hand a PDF, clip or file to another app you choose. Android: Intent.ACTION_SEND, FileProvider

• Read the text on another app's screen (Helper bubble). Accessibility text only, never pictures. You turn the service on yourself in Android Settings. Android: AccessibilityService, AccessibilityNodeInfo, TYPE_ACCESSIBILITY_OVERLAY

• Use the tablet for you (Hands). Taps and types in apps you allow, with a STOP button. Asks before buying, sending, posting or deleting. Never types passwords. Android: AccessibilityService.performAction, dispatchGesture

• Floating windows inside SourceBots. Replies, references, pictures and pages in movable windows. They hide when the app locks. Android: in-app views (no system overlay permission)

• Schedules. A bot can run at times you pick, including when the app is closed, and after a reboot. Android: AlarmManager, SCHEDULE_EXACT_ALARM, JobScheduler, RECEIVE_BOOT_COMPLETED, NotificationManager

• Business reminders. A notification can open a draft message. You send it yourself. Android: NotificationManager, POST_NOTIFICATIONS, AlarmManager

• Put an event on your calendar. Opens your Calendar app with the event filled in. You tap Save there. Android: Intent.ACTION_INSERT, CalendarContract.Events

• Email (read and send). Inbox and write, after you confirm Send. Uses a connection you saved. Android: INTERNET (SMTP/IMAP)

• Post, buy, delete, or call an API. Connections you add (with a confirm for buy and delete). Secrets stay encrypted and are never shown to a brain. Android: INTERNET; encrypted app-private storage

• Draft an SMS, email or chat message in another app. SourceBots fills the draft. You send it in the other app. Android: Intent.ACTION_SENDTO (smsto:, mailto:), https://wa.me

• Google Drive. List files, download a copy to Download/SourceBots, and upload after you confirm. Android: INTERNET (Drive API); MediaStore / Downloads

• Pick a file on this tablet. Used for uploads, picture clips, and other tools that need a file you choose. Android: Storage Access Framework (Intent.ACTION_OPEN_DOCUMENT)

• PDF invoices. Written on this tablet and saved to Download/SourceBots. You can open or share them. Android: android.graphics.pdf.PdfDocument

• Picture to video clip. An 8-second zoom-and-pan clip from 1 to 3 pictures, made on this tablet. It is not generated video. Android: MediaCodec, MediaMuxer, ACTION_OPEN_DOCUMENT, MediaStore

• Install updates. Checks the package and signing key. You tap Install, then Android asks again. Nothing installs by itself. Android: REQUEST_INSTALL_PACKAGES, FileProvider, Android package installer

• Change or create apps on your private GitHub. The build happens on GitHub, not on this tablet. You tap Install when the file is ready. Android: INTERNET (GitHub API and Actions)

• Termux commands. One command after you confirm, including starting or stopping the tablet brain. Android: com.termux.permission.RUN_COMMAND

• App lock. A lock screen after 30 seconds in the background. Screenshots are blocked while it is locked. The Helper bubble hides while it is showing. Android: in-app lock; WindowManager.LayoutParams.FLAG_SECURE

• Tasks and business records. Task lists, customers, stock, orders and money, kept on this tablet. Android: app-private storage

• Today's report and the activity log. What this tablet logged, including scheduled runs. Nothing is sent away. An optional daily report notification at 9 PM. Android: app-private storage; NotificationManager

• Open a link or a PDF. Hands the link or file to another app on this tablet. Android: Intent.ACTION_VIEW

• Permissions screen. Shows what is allowed and opens Android Settings. SourceBots never turns a permission on for you. Android: Settings.ACTION_APPLICATION_DETAILS_SETTINGS, ACTION_NOTIFICATION_SETTINGS, ACTION_ACCESSIBILITY_SETTINGS, ACTION_MANAGE_UNKNOWN_APP_SOURCES

• Reference notes about your other apps. Notes the brains can use (More → GSAI and Sevz knowledge). Android: app assets

Doable later
Not in the app yet. Each one has a real Android tool (or a network API you would have to allow) that could support it later.

• Attach files or photos to a chat. Not in the app yet. The tablet already lets an app pick a file or a photo this way. Android: Intent.ACTION_GET_CONTENT, Photo Picker (PickVisualMedia), ACTION_OPEN_DOCUMENT

• Streaming replies in a typed chat. Open dialogue already streams sentence by sentence. The typed chat list does not stream yet. Android: HTTP Server-Sent Events (already used in Open dialogue)

• Notifications for Tasks. Not in the app yet. Business reminders already notify with the same tools. Android: NotificationManager, POST_NOTIFICATIONS

• Home-screen widgets. A widget on the home screen is possible. Not built yet. (This is not a web-hosted widget.) Android: AppWidgetProvider, AppWidgetManager

• Start a job from the internet (push). A message from the internet could wake a scheduled kind of job. Not built yet. Android: Firebase Cloud Messaging or a similar push API; WorkManager

• Look at a photo you pick and describe it. Doable inside SourceBots after you pick a photo. Not through the Helper bubble or Hands. Android: Photo Picker or ACTION_OPEN_DOCUMENT, then INTERNET to a vision model, or on-device ML Kit Image Labeling

• Read text out of a photo you pick. Doable inside SourceBots after you pick a photo. Not through the Helper bubble or Hands. Android: ML Kit Text Recognition / TextRecognizer

• Take a photo for a bot. You would allow the camera when asked. Not built yet. Android: Intent.ACTION_IMAGE_CAPTURE or CameraX, CAMERA permission

• Read a PDF or document you pick. Open a file you choose and use its pages or text. Not built yet (invoices you create can already be opened). Android: PdfRenderer, ACTION_OPEN_DOCUMENT

• Web search as a tool. A first-class search or an in-app page view is possible. Not built as its own tool yet. Android: INTERNET plus a search API, or Custom Tabs / WebView

• Multi-step research with saved notes and sources. A longer research job that keeps notes and links is possible with tools already in the app. Not built as its own mode yet. Android: app logic plus INTERNET and app storage or Drive (no special Android API)

• Look up a contact (with your leave). Only if you allow Contacts. Not built yet. Android: ContactsContract, READ_CONTACTS

• Offer to place a phone call. Opens the Phone app with the number filled in. You place the call. No CALL_PHONE permission is needed. Android: Intent.ACTION_DIAL

• Location or a map, when you ask. Only while you are asking, in the foreground. Not built yet. Android: Fused Location Provider or LocationManager, ACCESS_COARSE_LOCATION or ACCESS_FINE_LOCATION; geo: / ACTION_VIEW

• Weather, when you ask. A forecast for a place you name, or for a location you allow at that moment. Not built yet. Android: INTERNET (a weather API); optionally location as above

• Read other apps' notifications (if you turn it on). You would turn this on yourself in Android Settings. One-time codes and password apps would still be refused. Android: NotificationListenerService

• Clipboard suggestions. Read or offer text from the clipboard when you ask. Not built yet. Android: ClipboardManager

• Set SourceBots as the tablet's assistant button. The hardware hold or gesture can open an assistant you choose. This is not a wake word from sleep. Android: RoleManager.ROLE_ASSISTANT, VoiceInteractionService

• Unlock with fingerprint or face, in addition to your code. Would sit beside the existing code. It would not replace the code, change the lock flow, or change the 30-second timeout unless you ask. Android: BiometricPrompt

• A Quick Settings tile or a home-screen shortcut. A tile or a shortcut could open a bot, a schedule or the Helper bubble. Not built yet. Android: TileService, ShortcutManager

• Print a page or an invoice. Send a page or a PDF to a printer. Not built yet (you can already share the PDF). Android: PrintManager

• On-device translation. Translate text on this tablet or through a model you allow. Not built yet. Android: ML Kit Translation, or INTERNET to a model

• A browser panel inside the app. Open a page beside a chat. Not built yet (links already open in your browser). Android: WebView or CustomTabsIntent

• Picture generation through an online model. Not built in SourceBots. Would need a provider you approve, and would stay hidden until tested. Android: INTERNET to an image API you allow (not an Android API)

• Generated video through an online model. Not built. The current Picture to video clip tool only zooms and pans still photos. Android: INTERNET to a video API you allow (not an Android API)

Declined
Will not be added. Either Android does not allow it, or it would cross a safety line.

• Turning a permission on by itself. SourceBots only opens the Settings page. You turn each permission on yourself. Android: Android does not allow an app to grant Accessibility, microphone, or other dangerous permissions to itself

• Reading password fields. A password field anywhere on the screen means the Helper bubble says "I can't read this screen." Android: AccessibilityNodeInfo password / isPassword fields are skipped

• Reading secure (FLAG_SECURE) windows. Android only reveals a secure window when a test capture fails. The helper asks for one and throws it away without opening it. Any failure, or Android older than 11, means it does not read. Android: AccessibilityService.takeScreenshot probe, buffer closed unread; fail closed

• Reading banking, payment or wallet apps or screens. Known money apps, money words in an app's name, and money or secret screens in any app or browser are refused. The words you hear are "I can't read this screen." Android: package blocklist plus keyword checks in the accessibility text

• OCR or vision through the Helper bubble or Hands. Those tools read accessibility text only. They never look at pictures. Android: no MediaProjection; the test capture is never opened

• Saving or logging your lock code, passwords, PINs, card numbers or one-time codes. Connection secrets you save are stored encrypted and are never shown to a brain. That is separate from lock codes and cards, which are never stored. Android: not written or logged (no Android API is used for this)

• Installing anything on this tablet by itself. You tap Install, then Android's installer asks again. Android: REQUEST_INSTALL_PACKAGES is only used after you tap Install

• Paying for something itself, or storing a card. SourceBots never pays for you and never stores a card. Paid models are used only if you switch them on. Android: no Play Billing, no card storage

• Scheduled jobs that buy, delete, install, use Hands or build apps by themselves. Those actions wait for your tap. Email, Post and Do can run by themselves from a schedule. Android: app policy (AlarmManager still runs only the jobs that are allowed to run alone)

• Building apps on this tablet. Builds run on your private GitHub. You tap Install when the file is ready. Android: not possible in this app; no on-device build toolchain

• A wake word that listens from sleep with no notification. Android reserves this for system assistants. A sideloaded app cannot do it. Open dialogue already uses a microphone foreground service during a call, which is different. Android: HotwordDetectionService / SoundTrigger (privileged / system)

• Taking over the tablet as device owner or administrator. That would give the app control of the whole tablet. It is not appropriate for SourceBots. Android: DevicePolicyManager device-owner provisioning

• Root access, or reading other apps' private files. SourceBots only sees what you share, what a connection allows, or what you grant through Accessibility or a file picker. Android: not possible without breaking the tablet's sandbox

• Reading your SMS inbox or call log as a research source. Drafting an SMS for you to send (ACTION_SENDTO) is already built. Reading the inbox or the call log is not, and will not be added. Android: READ_SMS, READ_CALL_LOG (restricted)

• Tracking your location in the background. A one-time location, while you are asking, could be added later if you want it. Background tracking will not. Android: ACCESS_BACKGROUND_LOCATION will not be used

• Changing secure system settings by itself. SourceBots will not change system settings behind your back. Android: WRITE_SECURE_SETTINGS is reserved for system apps

• Reading one-time codes out of notifications or password managers. Codes, verification messages and password-manager windows are never used as a source. Android: even if NotificationListenerService is added later, codes and password apps stay off limits

• Team or shared-account permissions. SourceBots does not manage other people's accounts or assistants. Android: no Android API; this app is for one person on this tablet

• Bypassing the app lock, or showing the Helper bubble while SourceBots is locked. The lock code, the lock flow and the 30-second timeout stay as they are. The bubble hides while the lock is showing and comes back after you enter your code. Android: in-app lock; HelperService.setAppLocked


## Files
- New: `FeatureList.java`, `tests/FeatureListTest.java`.
- Changed: `MainActivity.java` (the page, About 0.7.5, the short Not yet summary, the floating-windows copy of the page), `app/build.gradle` (0.7.5 / vc15), `build.yml` (runs FeatureListTest).

## Tested
- FeatureListTest (390 checks): every item has a name, a status, an Android API and a note; the built / doable / declined coverage we care about is present; the page has its title and three sections; the short summary still points at the page; the list text does not contain forbidden product names.
- Compiles in CI with the rest of the unit tests.

## Untested
- The new page has not been opened on a device or emulator (no hardware virtualisation on this box). Everything else in the list that was already in 0.7.4 is still untested on a device.
