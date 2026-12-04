# Privacy Policy — Smart Attendance

**Last updated:** 4 December 2026
**App:** Smart Attendance (`com.smartattendance.app`)

## What this app does

Smart Attendance records employee attendance: check-in and check-out
times, shifts, leave and visit requests, and overtime, for the
organisation the employee belongs to.

## Data we collect

| Data | Why | Where it is stored |
|---|---|---|
| Name, email, phone, designation, department, employee ID | Identify the employee and manage attendance | Firebase Firestore (your organisation's data) |
| Check-in / check-out times and GPS location at the moment of punch | Prove the employee was at the workplace when punching in/out | Firestore |
| Selfie photo taken at punch | Photo proof that the employee punched in person | Firebase Storage, under the employee's own path |
| Leave and visit requests (dates, reason, purpose, place) | Approval workflow | Firestore |
| Account credentials (email + password) | Sign-in | Firebase Authentication (passwords are hashed by Firebase; we never see them) |

## Location

Location is captured **only at the moment you tap Check In or Check Out**,
while the app is open. The app does **not** track your location in the
background and never requests background-location permission. The location
is used only to check that you are inside your organisation's office
area (geofence) at punch time.

## Face check

When you take a selfie for a punch, the app checks on your own phone
(using Google ML Kit) that a face is present in the photo and compares
it with your enrolled profile photo. **Face matching happens entirely
on your device. No face template or biometric data is uploaded to any
server.**

## Photos

Selfie photos are stored in Firebase Storage under your own employee
path. They are visible to your organisation's admin for verification
and are never shared with third parties or used for advertising.

## Data sharing

We do not sell, rent or share your personal data with third parties.
Data is processed only by Firebase (Google) as our backend provider,
under Google's privacy terms, and only inside your own organisation.

## Data retention and deletion

- Attendance records are kept while you are employed by the organisation
  and as long as the organisation keeps the account.
- You can delete your account at any time from **Profile → Delete my
  account**. This deletes your account and your attendance data.
- An admin can also deactivate or delete an employee account.

## Children

This app is for employees of an organisation. It is not directed at
children under 13.

## Changes

If this policy changes, the new version will be posted here and the
"Last updated" date will change.

## Contact

For questions about this policy or your data, contact your
organisation's admin, or the app publisher at the email listed in the
Google Play store listing.
