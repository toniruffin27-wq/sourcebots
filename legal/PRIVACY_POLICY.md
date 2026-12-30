# Source Bots privacy policy

Source Bots is a single-user app for Kate. It has no accounts, ads, analytics, or tracking.

## Data kept on this device

- Bots, chats, tasks, business records, schedules, activity logs and research notes live in app-private storage.
- App lock hashes, failed tries and lockout deadlines are stored locally and survive restart.
- Logins, card details, API keys and GitHub tokens use Android Keystore-backed encryption where available. Bots see
  placeholders, never secret values. Card security codes are not saved.
- Files you pick stay on the tablet unless you send them to a service you chose.

## Network and services

- Remote calls use HTTPS. Plain HTTP is allowed only on loopback (`127.0.0.1`, `localhost`) for local tests and the
  tablet brain.
- The Source Cloud bridge URL and baked bridge secret are part of the app. The secret is never logged or shown.
- You may connect email, Google Drive, GitHub, model providers and other services. Their own terms and privacy
  policies apply. Data goes only to the service you configured for that feature.
- Issue reports stay in a local outbox until you add a GitHub token. They contain the app version, severity,
  category, code, a short message and a redacted stack trace. Tokens, emails and secrets are redacted before send.

## Contact

This is a personal app for Kate. There is no third-party data sale or sharing.
