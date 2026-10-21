# Verification report

## Scope and inspected sources

Both requested source roots were accessible:

- Android: `C:\Users\carlo\AndroidStudioProjects\FitSync`
- PHP admin: `C:\xampp\htdocs\fitsync-admin-remake9-app-theme\fitsync-admin`

Inspected Android repositories and models under `app/src/main/java/com/example/fitsync/data/`, relevant app theme code, attendance/scheduling/payment/authentication flows, and the PHP Firestore wrapper, shared flow helpers, admin pages and rules. The nested PHP `fitsync-admin` copy is an older/different variant that uses `members/{memberId}` with abbreviated fields such as `fn`, `ln`, `type` and `exp`, while the primary PHP site and Android app use `users/{uid}`. It is called out separately in the inventory and was not merged into the primary model. The Android `google-services.json` exists, but was not opened to avoid reproducing configuration identifiers; credential-named JSON files were also not opened. Firestore rules were inspected; the separate Realtime Database `database.rules.json` denies client reads and writes. No live Firebase access was attempted.

## Verified paths

- `users/{uid}`: Android AuthRepository creates/loads/updates a member profile. PHP admin resolves and updates user documents. Firebase Auth UID is the app document ID; the separate `memberId` is used by many PHP operational flows.
- `requests/{code}`: Android batch-writes a pending request. PHP reads, confirms, rejects or cancels it. The app request stores `uid`, `plan`, `rateId`, `status`, `createdAt`, `source`, `mock`, `method`, `channel`, `ref` and `amountShown`.
- `visits/{visitId}`: Android creates transactionally with deterministic UID/date/time IDs; PHP also consumes and updates this collection. The field conventions differ.
- `rates/{rateId}`: PHP manages the collection; Android reads only `cat == Gym` plans.
- `payments/{paymentId}`: PHP creates and administers payment records. The app does not directly create these records in its mock checkout path.
- `settings/gymInfo`, `settings/occupancy`: Android listeners read these documents. PHP writes occupancy and uses a separate legacy-style `settings/gym` document. `settings/appTheme` is read by Android; PHP theme code also uses `settings/theme`.
- `checkins/{generatedId}`, `walkins/{walkinId}`, `notices/{generatedId}`, `audit/{generatedId}`, `faces/{memberId}`, `trusted/{hash}`, `walkqr/FS-WALKIN`: PHP paths found in source operations.
- `notifications/{memberId}/items/{generatedId}`: PHP wrapper explicitly maps notification paths to this subcollection.

The PHP Firestore wrapper's `getReference()` interface resembles Realtime Database paths. The wrapper resolves collection/document/field paths. Do not interpret a path such as `settings/gym/open` as a three-level Firestore hierarchy: it means field `open` inside document `settings/gym`.

## Android and PHP differences

- **Authentication:** Android uses Firebase Authentication directly. PHP admin authentication is session-based; its Firestore wrapper uses a service account. PHP writes through the server API and is not constrained by client security rules in the same way as Android clients.
- **Member identifiers:** Android profile documents are keyed by Auth UID and create an `FS-...` member code. PHP operational features commonly use that member code, then resolve it to the user document ID. Payment requests link by UID.
- **Nested PHP copy:** The nested older site copy directly uses a `members/{memberId}` collection, unlike the primary site's `users/{uid}` schema. Its current deployment status is unknown.
- **Visits:** Android writes `userId`, `date`, `time`, `scheduledAt`, `status`, `createdAt`, and sometimes `updatedAt`, with status values `scheduled`/`cancelled`. PHP normalizes app visits for its UI and supports additional fields such as `mid`, `slot`, `st`; some PHP desk flows write a different representation.
- **Payments:** Android writes a pending request with `amountShown` and mock payment metadata. PHP confirmation creates a separate `payments` document and updates membership fields. A pending app request alone does not activate membership.
- **Settings:** Android reads `settings/gymInfo`, `settings/occupancy`, and `settings/appTheme`; PHP also uses `settings/gym`, `settings/theme`, and `settings/appTheme`. These similarly named documents are not interchangeable based on code evidence.
- **Attendance and QR:** PHP handles check-in/check-out and attendance state in `checkins` and user fields such as `inside`. Android provides the member QR and visit scheduler, but no Android Firestore check-in write was found.
- **Announcements/equipment:** PHP writes announcement logs and per-member notifications. Gym equipment is represented as the `equipment` array in `settings/gymInfo`; no separate equipment collection was found.

## Gaps, inconsistencies and unverified points

- Field inventories are writer/reader observations, not required schemas. Optional fields and old records may differ.
- PHP includes legacy compatibility and conversion logic for visit fields. It is unclear which variants currently exist in production data.
- `payments` can refer to members through different identifiers depending on writer/workflow; inspect actual records to confirm consistency.
- The exact fields and Firestore value type of `faces/{memberId}.d` are not established here; it stores an encoded face template and should be verified without copying biometric/member data into thesis artifacts.
- `settings/theme` and `settings/appTheme` are both present in source. Their current use and relative authority require runtime/admin verification.
- Firestore rules explicitly cover only a subset of observed collections. Rules are not proof that a collection exists or that writes succeed. Admin service-account writes can bypass client rules.
- The inspected rules allow Android client operations for users, requests, visits, rates, `settings/gymInfo`, `settings/appTheme`, and `settings/occupancy`; the PHP admin also accesses other server-only collections. The legacy `members` model is not covered by these rules.
- No direct Android Firestore write for attendance, equipment status, or an announcement feed was identified. QR check-in appears to be implemented on the PHP/admin side. Equipment appears as gym information, not a status-management collection.
- The conceptual ERD relationships are logical associations only. Firestore does not enforce foreign keys or cardinality.

## Feature status from source evidence

- **Implemented in code:** Firebase Auth registration/login and profile storage; plan and gym-info listeners; pending membership request submission; PHP-side request confirmation/rejection and membership activation; visit scheduling/cancellation; PHP attendance/check-in/out; admin rate and payment management; gym details and occupancy listeners; PHP announcements and member notifications; face enrollment/consent paths.
- **Partially implemented or variant-dependent:** Visit interoperability between Android and PHP; QR attendance is primarily admin-side; theme has multiple document paths; equipment is a list in gym information rather than a distinct status model.
- **Not established as implemented:** A distinct equipment-status collection, Android-written attendance documents, and an Android announcement collection/feed. Do not describe these as present database features without further evidence.

## Manual Firebase Console verification

For thesis sign-off, inspect the deployed Firestore database read-only and compare representative, redacted records against this inventory. Confirm collection presence, actual optional-field coverage and types; whether both settings theme documents are in use; document-ID conventions for PHP-created visits; payment/request linkage conventions; and deployed security rules. Also confirm that test/seed artifacts are not being mistaken for live operational records. This report does not claim a live database inspection.
