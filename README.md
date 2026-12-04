# Smart Attendance

Employee attendance app for Google Play — check in/out with exact time,
GPS geofence + selfie proof, shifts & dated roster, overtime auto-calc,
leave & visit requests, monthly summaries, reports (PDF/Excel), and an
admin dashboard. Built for Pakistani small businesses, hospitals, schools,
hostels and shops: Urdu + English, light app, offline-first punch.

- **Package:** `com.smartattendance.app`
- **Stack:** Kotlin + Jetpack Compose (Material 3), MVVM, Firebase
  (Auth + Firestore + Storage), Room (offline punch queue), CameraX,
  ML Kit face detection (on-device), Play Services Location (foreground only)
- **Target:** API 36 (Android 16) · minSdk 26 (Android 8.0)
- **Reference:** KPITB "Smart Attendance Platform" — same green style,
  same Home/shift/summary shape, plus overtime, offline punch and Urdu.

## Status

v1.0 — complete build, committed locally. **Not yet on Play Store.**
The APK is produced by GitHub Actions after push (see below).

## Quick start (developer)

1. Clone the repo and open it in Android Studio (or use `./gradlew`).
2. **Firebase setup (required for login/attendance to work):**
   - Create a Firebase project at https://console.firebase.google.com
   - Add an Android app with package `com.smartattendance.app`
   - Download `google-services.json` and place it in `app/google-services.json`
   - Enable **Authentication → Email/Password**
   - Create a **Firestore** database (production mode) and deploy
     `firestore.rules` from this repo
   - Enable **Storage** and deploy `storage.rules`
3. Build: `./gradlew :app:assembleDebug` (works without Firebase config,
   but sign-in will fail at runtime until step 2 is done)
4. Release: needs the upload keystore — see "Release signing" below.

## First run (admin)

1. Install the app, tap **Sign In** — first create an account:
   create a user in Firebase Auth (console) or use the in-app flow:
   sign in with any Firebase Auth email/password, then **Create your
   organisation** (you become the admin, a default Morning Shift
   08:00–14:00 is created).
2. **Admin → Settings:** set the **office location** (stand at the office
   and tap "Set office location"), geofence radius (default 150 m),
   overtime rate (Rs./hour, default 500), late grace (default 15 min),
   weekly off day (default Sunday).
3. **Admin → Settings → Publish Roster** (14 days, Morning shift).
4. **Admin → Staff → Add Employee:** name, email, designation, shift.
   The app creates the login account and shows a **one-time temporary
   password** — share it with the employee; they change it in Profile.
5. Employee signs in, checks in with selfie + GPS, checks out the same way.

## Features (v1 — complete)

**Employee**
- Home: greeting + date, big Check In / Check Out buttons with exact
  punch time, Shift Information card ("Ends in Xh Ym"), Attendance
  Summary of the month (Present / Absent / Leaves / On Duty / Late),
  Overtime card (today's + month's OT hours and OT pay), Today's Activities
- Punch: front-camera selfie proof + GPS inside the office geofence
  (blocked outside, with distance shown) + on-device face check with
  ML Kit (face must be present; a mismatch is flagged for admin review
  but never silently blocks). Offline punch is queued in Room and
  auto-syncs when online, with visible sync state.
- Upcoming Shift Details: dated roster with the weekly off day shown
- Leave Request (Annual/Sick/Casual) + Visit / On-Duty Request with
  status tracking (Pending / Approved / Rejected); approved visits count
  as "On Duty"
- Attendance Report: monthly list + PDF and Excel (CSV) export to Downloads
- Profile: employee details, leave balances, Urdu/English toggle,
  Change Password, Sign Out, Delete My Account

**Admin**
- Dashboard: Today's Overview (Present / Absent / On Leave / Late /
  Overtime today), Staff List with check-in times, Pending Approvals
- Staff management: add (creates the login account), edit, deactivate
- Approvals: leave + visit with Approve/Reject (approval deducts the
  leave balance and notifies the employee)
- Settings: shifts (create), office location + geofence radius, OT rate,
  late grace, weekly off day, publish roster, load demo staff
- Reports: team daily report + per-employee monthly report, PDF/CSV export
- Notifications (in-app): late check-in alerts to admin, approval
  results to employees

**Demo data:** Admin → Settings → "Load demo staff" creates 3 clearly
marked DEMO employees with 4 days of punches, so reports can be tried
immediately. Delete them from Staff when done.

## Release signing (CI)

GitHub Actions (`.github/workflows/android.yml`) builds on every push
to `main`:

- **Debug APK** — always built (validates compilation, no secrets needed).
- **Signed Release APK + AAB** — only when `app/google-services.json`
  exists in the repo AND these repository secrets are set:
  `KEYSTORE_BASE64` (base64 of the upload keystore, alias `upload`),
  `STORE_PASSWORD`, `KEY_PASSWORD`.

Create the keystore once (keep it safe — losing it means a new app listing):

```bash
keytool -genkeypair -v -keystore my-upload-key.jks -alias upload \
  -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 my-upload-key.jks   # paste into the KEYSTORE_BASE64 secret
```

## Publishing to Google Play (user steps — not automated)

1. **Play Console account:** https://play.google.com/console — one-time
   US $25 fee. Personal account (government ID) or organisation account
   (needs a D-U-N-S number).
2. **Closed test (new personal accounts):** at least 12 testers opted in
   for 14 consecutive days before production access.
3. Upload the **AAB** from the CI release artifact (Play App Signing).
4. **Privacy policy** (required): a public URL — see `PRIVACY_POLICY.md`
   in this repo; host it (e.g. GitHub Pages) and link it in Play Console
   AND inside the app.
5. **Data safety form:** declare name, phone, location, photos,
   attendance records; location is foreground-only ("while using the
   app"); selfie photos are stored in Firebase Storage under the
   employee's own path.
6. **App access:** give Google test credentials (a demo admin + a demo
   employee account) or review will be rejected.
7. **Content rating, target audience, ads declaration, account
   deletion** (in-app + web link) — all mandatory before release.

## Privacy notes

- Location is captured **only at the moment of punch** (foreground).
  Background location is never requested.
- Selfie photos are sensitive data: stored in Firebase Storage under the
  employee's own path, never logged, never shared with third parties.
- Face matching runs **on-device only** (ML Kit); no face template is
  uploaded anywhere.
- No real person's name, ID or phone is hardcoded anywhere in this repo;
  all staff records are created by the admin at runtime.

## Project layout

```
app/src/main/java/com/smartattendance/app/
  MainActivity.kt            # NavHost + bottom nav + locale handling
  data/                      # Models, FirebaseRepo, SyncManager, Prefs, Room
  domain/                    # AttendanceLogic (OT/late/summary/roster),
                             # GeoUtils (haversine/geofence), FaceMatcher
  ui/                        # ViewModels + theme + components
  ui/screens/                # Login, Home, Punch, Shifts, Requests,
                             # Report, Profile, Admin*, Notifications
  util/                      # TimeUtils, LocationHelper, ExportUtils
app/src/main/res/values/strings.xml        # English
app/src/main/res/values-ur/strings.xml     # Urdu
```

## Known limitations (v1)

- Face "matching" is a lightweight on-device landmark heuristic, not a
  biometric-grade matcher — it flags, never hard-blocks.
- No QR kiosk, no payroll, no multi-branch (planned for v2).
- Firestore composite indexes: queries are written to avoid them
  (in-memory sorting), so no index setup is needed for v1.
