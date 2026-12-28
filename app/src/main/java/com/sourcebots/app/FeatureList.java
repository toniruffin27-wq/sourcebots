package com.sourcebots.app;

/** v0.7.5: a research-assistant capability list mapped to Android (built / doable / declined). Feature list only. */
public class FeatureList {
    public static final String BUILT = "built";
    public static final String DOABLE = "doable";
    public static final String DECLINED = "declined";
    public static final String VERSION = "0.8.17";

    public static final class Item {
        public final String name, status, api, note;
        Item(String name, String status, String api, String note) {
            this.name = name;
            this.status = status;
            this.api = api;
            this.note = note;
        }
    }

    public static final Item[] ALL = {
        // ----- built -----
        i("Chat with a bot you created", BUILT,
            "app-private storage (no special permission)",
            "Each bot keeps its own look, instructions, history and tasks on this tablet."),
        i("Online and on-tablet brains", BUILT,
            "INTERNET (HttpURLConnection); local HTTP to the tablet brain; Source Cloud bridge",
            "Source Cloud first with nothing to paste, then free online models, the tablet as a fallback, or tablet-only. Paid models only if you allow them."),
        i("Voice call (Open dialogue)", BUILT,
            "SpeechRecognizer, RecognizerIntent, RECORD_AUDIO, FOREGROUND_SERVICE_MICROPHONE, TextToSpeech",
            "A live spoken conversation that can continue in other apps. You can talk over it. It never runs actions."),
        i("Voice input in a chat or the Helper bubble", BUILT,
            "SpeechRecognizer, RECORD_AUDIO",
            "The microphone button in a chat, and Ask in the Helper bubble, turn your speech into text."),
        i("Spoken replies", BUILT,
            "Source Voice on 127.0.0.1:8096 (Kokoro-82M); TextToSpeech fallback",
            "A bot can talk in a voice, pitch and speed you pick, including in Open dialogue and the Helper bubble. Source Voice on this tablet is used first; Android speech is the fallback."),
        i("Share text in from another app", BUILT,
            "Intent.ACTION_SEND (text/*)",
            "After the lock, the text waits as a draft in a bot you pick. Nothing is sent until you tap SEND."),
        i("Share a file, invoice or clip out", BUILT,
            "Intent.ACTION_SEND, MediaStore content URI, FLAG_GRANT_READ_URI_PERMISSION",
            "Hand a PDF, clip or file to another app you choose."),
        i("Read the text on another app's screen (Helper bubble)", BUILT,
            "AccessibilityService, AccessibilityNodeInfo, TYPE_ACCESSIBILITY_OVERLAY",
            "Accessibility text only, never pictures. You turn the service on yourself in Android Settings."),
        i("Use the tablet for you (Hands)", BUILT,
            "AccessibilityService.performAction, dispatchGesture",
            "Taps and types in apps you allow, with a STOP button. Buys, pays, posts or deletes only when the task says so, without asking again. Never types passwords."),
        i("Floating windows inside SourceBots", BUILT,
            "in-app views (no system overlay permission)",
            "Replies, references, pictures and pages in movable windows. They hide when the app locks."),
        i("Schedules", BUILT,
            "AlarmManager, SCHEDULE_EXACT_ALARM, JobScheduler, RECEIVE_BOOT_COMPLETED, NotificationManager",
            "A bot can run at times you pick, including when the app is closed, and after a reboot."),
        i("Business reminders", BUILT,
            "NotificationManager, POST_NOTIFICATIONS, AlarmManager",
            "A notification can open a draft message. You send it yourself."),
        i("Put an event on your calendar", BUILT,
            "Intent.ACTION_INSERT, CalendarContract.Events",
            "Opens your Calendar app with the event filled in. You tap Save there."),
        i("Email (read and send)", BUILT,
            "INTERNET (SMTP/IMAP)",
            "Inbox and write, after you confirm Send. Uses a connection you saved."),
        i("Post, buy, delete, or call an API", BUILT,
            "INTERNET; encrypted app-private storage",
            "Connections you add. Buy and delete run right away on request, like post. Secrets stay encrypted and are never shown to a brain."),
        i("Draft an SMS, email or chat message in another app", BUILT,
            "Intent.ACTION_SENDTO (smsto:, mailto:), https://wa.me",
            "SourceBots fills the draft. You send it in the other app."),
        i("Google Drive", BUILT,
            "INTERNET (Drive API); MediaStore / Downloads",
            "List files, download a copy to Download/SourceBots, and upload after you confirm."),
        i("Pick a file on this tablet", BUILT,
            "Storage Access Framework (Intent.ACTION_OPEN_DOCUMENT)",
            "Used for uploads, picture clips, and other tools that need a file you choose."),
        i("PDF invoices", BUILT,
            "android.graphics.pdf.PdfDocument",
            "Written on this tablet and saved to Download/SourceBots. You can open or share them."),
        i("Picture to video clip", BUILT,
            "MediaCodec, MediaMuxer, ACTION_OPEN_DOCUMENT, MediaStore",
            "An 8-second zoom-and-pan clip from 1 to 3 pictures, made on this tablet. It is not generated video."),
        i("Install updates", BUILT,
            "REQUEST_INSTALL_PACKAGES, PackageInstaller, Android package installer",
            "Checks the package and signing key. You tap Install, then Android asks again. Nothing installs by itself."),
        i("Change or create apps on your private GitHub", BUILT,
            "INTERNET (GitHub API and Actions)",
            "The build happens on GitHub, not on this tablet. You tap Install when the file is ready."),
        i("Termux commands", BUILT,
            "com.termux.permission.RUN_COMMAND",
            "One command after you confirm, including starting or stopping the tablet brain."),
        i("Secure hand-over panel for logins and cards", BUILT,
            "a dedicated hand-over Activity, Android Keystore (AES-GCM), ClipboardManager (sensitive clip, cleared after 45 s)",
            "Logins and cards are encrypted on this tablet. Bots only see placeholders like {{login:netflix}}. You copy a value yourself, or a connection you wrote fills it in with no prompt."),
        i("Great Source sends to a named bot", BUILT,
            "exported activity for com.sourcebots.action.SEND_TO_BOT, getCallingPackage / getLaunchedFromPackage / getReferrer, PackageManager GET_SIGNING_CERTIFICATES",
            "\"Send that to my bot Robert\" in Great Source: the app lock first, then the nearest bot name (or a picker). It starts the bot only when Android confirms the real Great Source app sent it and you allowed it; otherwise it's a draft. Tap-gates stay."),
        i("Rundown of today, read aloud", BUILT,
            "TextToSpeech with UtteranceProgressListener, files/activity.json, Termux RUN_COMMAND with a result PendingIntent",
            "More \u2192 Rundown. A window listing only what was logged today (SourceBots' activity log, plus Sev's logs pulled through a Termux line you confirm), read aloud entry by entry with Play, Pause, Previous, Next and Stop. An empty day says Nothing was logged today."),
        i("Recurring payments with a PIN", BUILT,
            "PBKDF2WithHmacSHA256 (salted PIN hash), AlarmManager, NotificationManager, a Buy connection over INTERNET",
            "One merchant per rule, weekly or monthly. Payments are permitted with no blocks or PIN prompts; only a 2FA step the merchant asks for waits for you. Not a certified payment system."),
        i("App lock", BUILT,
            "in-app lock; LockSession; unrestricted screenshots",
            "The code is asked on a fresh start or when you tap Lock now. Home, app switch, screen timeout, DeX and Multi-Window never re-lock. Screenshots stay unrestricted. The Helper bubble hides while the lock is showing."),
        i("Tasks and business records", BUILT,
            "app-private storage",
            "Task lists, customers, stock, orders and money, kept on this tablet."),
        i("Today's report and the activity log", BUILT,
            "app-private storage; NotificationManager",
            "What this tablet logged, including scheduled runs. Nothing is sent away. An optional daily report notification at 9 PM."),
        i("Open a link or a PDF", BUILT,
            "Intent.ACTION_VIEW",
            "Hands the link or file to another app on this tablet."),
        i("Permissions screen", BUILT,
            "Settings.ACTION_APPLICATION_DETAILS_SETTINGS, ACTION_NOTIFICATION_SETTINGS, ACTION_ACCESSIBILITY_SETTINGS, ACTION_MANAGE_UNKNOWN_APP_SOURCES",
            "Shows what is allowed and opens Android Settings. SourceBots never turns a permission on for you."),
        i("Reference notes about your other apps", BUILT,
            "app assets",
            "Notes the brains can use (More \u2192 GSAI and Sevz knowledge)."),
        i("Web search and web pictures", BUILT,
            "WebView, INTERNET, DuckDuckGo with kp=1",
            "Free search and picture results with strict safe search. Online access can be turned off in Settings. Pages open in the in-app browser."),
        i("A browser panel inside the app", BUILT,
            "WebView (https only, no file access, no saved passwords)",
            "Open a page beside a chat. Addresses that are not https stay out. You can still open a page in your own browser."),
        i("Bot runtime API on this tablet", BUILT,
            "ServerSocket bound to 127.0.0.1:8097, Authorization Bearer token",
            "Local apps can create bots, send prompts, read transcripts and schedule wakes. Loopback only, a token is required, and a bot is deleted only after confirmed=true."),
        i("Text from a PDF attached to a bot", BUILT,
            "pure Java PDF text extract (FlateDecode, Tj/TJ)",
            "The bot runtime reads the text layer of a PDF you attach. Scanned, image-only, or encrypted PDFs are reported plainly. Picking a PDF in a typed chat is still not built."),
        i("Sister apps hand work in without the lock screen", BUILT,
            "exported ECOSYSTEM_HANDOFF, signature-level ECOSYSTEM_AUTH, Binder calling-uid cert pin",
            "Sevz, Great Source AI or SourceHub, when Android confirms their signing key, can hand a summary to a bot without the lock screen. Anyone else is refused."),

        // ----- doable -----
        i("Attach files or photos to a chat", DOABLE,
            "Intent.ACTION_GET_CONTENT, Photo Picker (PickVisualMedia), ACTION_OPEN_DOCUMENT",
            "Not in the app yet. The tablet already lets an app pick a file or a photo this way."),
        i("Streaming replies in a typed chat", DOABLE,
            "HTTP Server-Sent Events (already used in Open dialogue)",
            "Open dialogue already streams sentence by sentence. The typed chat list does not stream yet."),
        i("Notifications for Tasks", DOABLE,
            "NotificationManager, POST_NOTIFICATIONS",
            "Not in the app yet. Business reminders already notify with the same tools."),
        i("Home-screen widgets", DOABLE,
            "AppWidgetProvider, AppWidgetManager",
            "A widget on the home screen is possible. Not built yet. (This is not a web-hosted widget.)"),
        i("Start a job from the internet (push)", DOABLE,
            "Firebase Cloud Messaging or a similar push API; WorkManager",
            "A message from the internet could wake a scheduled kind of job. Not built yet."),
        i("Look at a photo you pick and describe it", DOABLE,
            "Photo Picker or ACTION_OPEN_DOCUMENT, then INTERNET to a vision model, or on-device ML Kit Image Labeling",
            "Doable inside SourceBots after you pick a photo. Not through the Helper bubble or Hands."),
        i("Read text out of a photo you pick", DOABLE,
            "ML Kit Text Recognition / TextRecognizer",
            "Doable inside SourceBots after you pick a photo. Not through the Helper bubble or Hands."),
        i("Take a photo for a bot", DOABLE,
            "Intent.ACTION_IMAGE_CAPTURE or CameraX, CAMERA permission",
            "You would allow the camera when asked. Not built yet."),
        i("Read a PDF or document you pick", DOABLE,
            "PdfRenderer, ACTION_OPEN_DOCUMENT",
            "Open a file you choose and use its pages or text. Not built yet (invoices you create can already be opened)."),
        i("Multi-step research with saved notes and sources", DOABLE,
            "app logic plus INTERNET and app storage or Drive (no special Android API)",
            "A longer research job that keeps notes and links is possible with tools already in the app. Not built as its own mode yet."),
        i("Look up a contact (with your leave)", DOABLE,
            "ContactsContract, READ_CONTACTS",
            "Only if you allow Contacts. Not built yet."),
        i("Offer to place a phone call", DOABLE,
            "Intent.ACTION_DIAL",
            "Opens the Phone app with the number filled in. You place the call. No CALL_PHONE permission is needed."),
        i("Location or a map, when you ask", DOABLE,
            "Fused Location Provider or LocationManager, ACCESS_COARSE_LOCATION or ACCESS_FINE_LOCATION; geo: / ACTION_VIEW",
            "Only while you are asking, in the foreground. Not built yet."),
        i("Weather, when you ask", DOABLE,
            "INTERNET (a weather API); optionally location as above",
            "A forecast for a place you name, or for a location you allow at that moment. Not built yet."),
        i("Read other apps' notifications (if you turn it on)", DOABLE,
            "NotificationListenerService",
            "You would turn this on yourself in Android Settings. One-time codes and password apps would still be refused."),
        i("Clipboard suggestions", DOABLE,
            "ClipboardManager",
            "Read or offer text from the clipboard when you ask. Not built yet."),
        i("Set SourceBots as the tablet's assistant button", DOABLE,
            "RoleManager.ROLE_ASSISTANT, VoiceInteractionService",
            "The hardware hold or gesture can open an assistant you choose. This is not a wake word from sleep."),
        i("Unlock with fingerprint or face, in addition to your code", DOABLE,
            "BiometricPrompt",
            "Would sit beside the existing code. It would not replace the code, change the lock flow, or change the 30-second timeout unless you ask."),
        i("A Quick Settings tile or a home-screen shortcut", DOABLE,
            "TileService, ShortcutManager",
            "A tile or a shortcut could open a bot, a schedule or the Helper bubble. Not built yet."),
        i("Print a page or an invoice", DOABLE,
            "PrintManager",
            "Send a page or a PDF to a printer. Not built yet (you can already share the PDF)."),
        i("On-device translation", DOABLE,
            "ML Kit Translation, or INTERNET to a model",
            "Translate text on this tablet or through a model you allow. Not built yet."),
        i("Picture generation through an online model", DOABLE,
            "INTERNET to an image API you allow (not an Android API)",
            "Not built in SourceBots. Would need a provider you approve, and would stay hidden until tested."),
        i("Generated video through an online model", DOABLE,
            "INTERNET to a video API you allow (not an Android API)",
            "Not built. The current Picture to video clip tool only zooms and pans still photos."),

        // ----- declined -----
        i("Turning a permission on by itself", DECLINED,
            "Android does not allow an app to grant Accessibility, microphone, or other dangerous permissions to itself",
            "SourceBots only opens the Settings page. You turn each permission on yourself."),
        i("Reading password fields", DECLINED,
            "AccessibilityNodeInfo password / isPassword fields are skipped",
            "A password field anywhere on the screen means the Helper bubble says \"I can't read this screen.\""),
        i("Reading protected system windows", DECLINED,
            "AccessibilityService.takeScreenshot probe, buffer closed unread; fail closed",
            "Android only reveals a secure window when a test capture fails. The helper asks for one and throws it away without opening it. Any failure, or Android older than 11, means it does not read."),
        i("Reading banking, payment or wallet apps or screens", DECLINED,
            "package blocklist plus keyword checks in the accessibility text",
            "Known money apps, money words in an app's name, and money or secret screens in any app or browser are refused. The words you hear are \"I can't read this screen.\""),
        i("OCR or vision through the Helper bubble or Hands", DECLINED,
            "no MediaProjection; the test capture is never opened",
            "Those tools read accessibility text only. They never look at pictures."),
        i("Showing a saved password or card number to a bot, or logging it", DECLINED,
            "placeholders only; any saved user name, password or card number in text bound for a brain is swapped for its placeholder",
            "Bots see {{login:name}} or {{card:name}}, never the value. The activity log records that a value was copied, never the value. Your lock code is never written or logged."),
        i("Saving a card security code (CVC) or one-time codes", DECLINED,
            "not stored anywhere",
            "You type the security code or a one-time code yourself when a site asks."),
        i("Installing anything on this tablet by itself", DECLINED,
            "REQUEST_INSTALL_PACKAGES is only used after you tap Install",
            "You tap Install, then Android's installer asks again."),
        i("Paying without a payment rule", DECLINED,
            "no Play Billing; payments run from a rule you set up",
            "Bots can't create, change or run payment rules. A 2FA or one-time code the merchant asks for waits for you. Paid models are used only if you switch them on."),
        i("Making up a summary of your day", DECLINED,
            "the Rundown reads only real log entries",
            "No AI-written recap: an entry appears only if it was logged, and a Sev line without a time is left out and counted."),
        i("Answering a 2FA or one-time-code step for you", DECLINED,
            "not possible from an app, and not wanted",
            "A payment that hits a verification step stops. You finish it with the merchant yourself."),
        i("Scheduled jobs that buy, delete, install, use Hands or build apps by themselves", DECLINED,
            "app policy (AlarmManager still runs only the jobs that are allowed to run alone)",
            "Those actions wait for your tap. Email, Post and Do can run by themselves from a schedule."),
        i("Building apps on this tablet", DECLINED,
            "not possible in this app; no on-device build toolchain",
            "Builds run on your private GitHub. You tap Install when the file is ready."),
        i("A wake word that listens from sleep with no notification", DECLINED,
            "HotwordDetectionService / SoundTrigger (privileged / system)",
            "Android reserves this for system assistants. A sideloaded app cannot do it. Open dialogue already uses a microphone foreground service during a call, which is different."),
        i("Taking over the tablet as device owner or administrator", DECLINED,
            "DevicePolicyManager device-owner provisioning",
            "That would give the app control of the whole tablet. It is not appropriate for SourceBots."),
        i("Root access, or reading other apps' private files", DECLINED,
            "not possible without breaking the tablet's sandbox",
            "SourceBots only sees what you share, what a connection allows, or what you grant through Accessibility or a file picker."),
        i("Reading your SMS inbox or call log as a research source", DECLINED,
            "READ_SMS, READ_CALL_LOG (restricted)",
            "Drafting an SMS for you to send (ACTION_SENDTO) is already built. Reading the inbox or the call log is not, and will not be added."),
        i("Tracking your location in the background", DECLINED,
            "ACCESS_BACKGROUND_LOCATION will not be used",
            "A one-time location, while you are asking, could be added later if you want it. Background tracking will not."),
        i("Changing secure system settings by itself", DECLINED,
            "WRITE_SECURE_SETTINGS is reserved for system apps",
            "SourceBots will not change system settings behind your back."),
        i("Reading one-time codes out of notifications or password managers", DECLINED,
            "even if NotificationListenerService is added later, codes and password apps stay off limits",
            "Codes, verification messages and password-manager windows are never used as a source."),
        i("Team or shared-account permissions", DECLINED,
            "no Android API; this app is for one person on this tablet",
            "SourceBots does not manage other people's accounts or assistants."),
        i("Bypassing the app lock, or showing the Helper bubble while SourceBots is locked", DECLINED,
            "in-app lock; HelperService.setAppLocked",
            "The lock code, Lock now and the lock flow stay as they are. The bubble hides while the lock is showing and comes back after you enter your code. Only a signature-verified sister app may hand work in without the lock; nothing else can."),
    };

    private static Item i(String name, String status, String api, String note) {
        return new Item(name, status, api, note);
    }

    public static int count(String status) {
        int n = 0;
        for (Item it : ALL) if (status.equals(it.status)) n++;
        return n;
    }

    public static String heading(String status) {
        if (BUILT.equals(status)) return "Built";
        if (DOABLE.equals(status)) return "Doable later";
        if (DECLINED.equals(status)) return "Declined";
        return status;
    }

    public static String headingNote(String status) {
        if (BUILT.equals(status))
            return "In this app today. Some of these have only been checked with computer tests, not yet on a tablet.";
        if (DOABLE.equals(status))
            return "Not in the app yet. Each one has a real Android tool (or a network API you would have to allow) that could support it later.";
        if (DECLINED.equals(status))
            return "Will not be added. Either Android does not allow it, or it would cross a safety line.";
        return "";
    }

    public static String line(Item it) {
        return it.name + "\n" + it.note + "\nAndroid: " + it.api;
    }

    public static String intro() {
        return "This page lists research-assistant capabilities on this tablet, mapped to the Android tool each one uses.\n\n"
            + "Built is in the app today. Doable later could be added with Android's own tools (or a network API you would have to allow). Declined will not be added.\n\n"
            + "SourceBots " + VERSION + ".";
    }

    public static String pageText() {
        StringBuilder sb = new StringBuilder();
        sb.append("What works and what's not yet\n\n");
        sb.append(intro()).append("\n");
        String[] sts = { BUILT, DOABLE, DECLINED };
        for (String st : sts) {
            sb.append("\n").append(heading(st)).append("\n");
            sb.append(headingNote(st)).append("\n");
            for (Item it : ALL) {
                if (!st.equals(it.status)) continue;
                sb.append("\n\u2022 ").append(it.name).append(". ").append(it.note)
                    .append(" Android: ").append(it.api).append("\n");
            }
        }
        return sb.toString();
    }

    public static String notYetSummary() {
        return "The full list of what is built, doable later, or declined (with the Android tool for each) is under More \u2192 What works and what's not yet.\n"
            + "\u2022 Not in the app yet: attaching files or photos to a chat; streaming in a typed chat (Open dialogue already streams); notifications for Tasks; home-screen widgets; jobs started from the internet; looking at a photo or document you pick\n"
            + "\u2022 Schedules can't buy, delete, install, use Hands or build apps by themselves: those wait for your tap (Email, Post and Do run by themselves)\n"
            + "\u2022 Building on the tablet itself: not possible; builds run on your private GitHub (More \u2192 Change or create apps) and install with your tap\n"
            + "\u2022 The Helper bubble and Hands never read pictures, password fields, secure screens, or banking, payment and wallet apps";
    }

    /** All list text, for a forbidden-name check. */
    public static String allWords() {
        StringBuilder sb = new StringBuilder(intro());
        sb.append('\n').append(notYetSummary()).append('\n').append(pageText());
        for (Item it : ALL) {
            sb.append('\n').append(it.name).append('\n').append(it.status)
                .append('\n').append(it.api).append('\n').append(it.note);
        }
        return sb.toString();
    }

}
