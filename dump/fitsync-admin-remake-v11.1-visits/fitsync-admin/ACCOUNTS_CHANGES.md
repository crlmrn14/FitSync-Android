# Accounts feature + audit log removed

Copy these files over the same paths in fitsync-admin (config.php is NOT touched):

  NEW      accounts.php, account.php, includes/authadmin.php
  CHANGED  includes/bootstrap.php, includes/layout.php, member.php, README.md,
           scripts/check.php, scripts/migrate-to-firestore.php
  DELETE   audit.php

## Accounts (admin only) - sidebar: Accounts
- accounts.php  : list of every login created in the Android app (Firebase Authentication, project fitsync-0067),
                  merged with the app profile in Firestore users/{uid}. Search + filters (Active / Disabled / No profile).
- account.php   : VIEW  uid, member ID, created, last sign-in, sign-in method, verified, membership
                  UPDATE first/last name, phone, email, new password, email verified
                  DISABLE / ENABLE the login (also sets the profile accountStatus)
                  DELETE the login + users/{uid} + the member's notifications
- Staff/admin emails listed in config.php cannot be deleted, disabled or have their email changed here.

## One-time Google Cloud check (needed for the Auth connection)
The service account (fitsync-0067-firebase-adminsdk-...) must be allowed to manage users:
  - Google Cloud Console > APIs & Services: "Identity Toolkit API" enabled
  - IAM: the service account has "Firebase Authentication Admin" (the default Firebase Admin SDK role already has it)
If it is missing, the Accounts page shows a clear message saying so.

## Audit log removed
audit.php and the sidebar item are gone. audit() in includes/bootstrap.php is now an empty function (so the
existing audit(...) calls in other pages do nothing). Nothing is written to the "audit" collection any more.
Old entries already in Firestore "audit" stay there until you delete that collection in the Firebase console.
