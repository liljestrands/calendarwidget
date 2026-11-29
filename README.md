# Agenda Widget

A resizable Android home screen widget that lists upcoming events from the Google calendars synced on the phone.

- All-day events as soft chips at the top of each day
- Events happening now get a highlighted card with time left and a progress bar
- The next event gets a countdown (minutes when it is under 3 hours away)
- End times in small grey text, and events that cross midnight shown as → Tue / ← Mon
- Settings: calendars, days ahead (1–14), hide declined events, end times, background opacity

Reads the phone's own calendar storage (read-only). No sign-in and no internet permission.

## Build
Push to GitHub. The "Build APK" workflow (Actions tab) produces `agenda-widget-apk`.
The signing key in `app/keystore` is fixed, so new builds install over old ones.
