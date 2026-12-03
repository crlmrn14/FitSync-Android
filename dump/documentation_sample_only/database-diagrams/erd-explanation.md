# Conceptual ERD explanation

The conceptual ERD describes the main things FitSync manages, without implying that Firestore stores them as relational tables. In the implementation, each Firestore collection contains documents, and a document may contain optional or differently typed fields. The diagram is a logical summary of those records and their connections.

## Entities and relationships

- **Member** represents a member profile in `users/{uid}`. Firebase Authentication supplies the UID used as the Firestore document ID. The profile also has a separate human-readable `memberId`; the two identifiers serve different purposes.
- **Membership plan** represents a rate in `rates/{rateId}`. The Android app displays Gym-category rates. The PHP website also manages Walk-in rates.
- **Membership request** represents a member's app-submitted request to pay for a plan. A request stores the member UID and rate ID as ordinary values. PHP may confirm or cancel the request and, on successful confirmation, update the member's membership fields.
- **Visit** represents a planned facility visit. A member can have multiple visit records, while each Android visit carries one `userId`. The Android document ID is derived from the UID and requested date/time. PHP converts records into a member-code-oriented view and also supports desk-side visit handling.
- **Payment** represents a payment record created by PHP. It records amount, category, item, payment method and status; it may be associated with a member and a rate. The app's mock checkout first creates a pending membership request rather than directly writing a payment record.
- **Check-in** represents an attendance session, typically with an entry time and an optional exit time. PHP writes these records; the QR flow is handled through admin-side scanning. No Android Firestore attendance collection write was found.
- **Member notification** represents a message sent to an individual. In Firestore it is nested at `notifications/{memberId}/items/{notificationId}`.
- **Announcement** represents an admin broadcast log in `notices`. Per-member notification records are written separately for targeted members.
- **Admin** is shown only as the actor publishing announcements. The inspected code does not establish a matching Firestore Admin collection, so it is not presented as a stored Firestore entity.

## Cardinalities and limits

The diagram shows one member to many visits, requests and notifications. A payment or check-in can have no member association in walk-in/front-desk flows, or can be associated with a member; a member can have many such records. It shows a plan as selectable for multiple requests and payments. These are logical cardinalities inferred from the fields and application workflows. Firestore does not enforce them as foreign-key constraints. For example, a `requests.uid` value does not make Firestore guarantee that a corresponding `users/{uid}` document exists.

Some PHP pages support records that have no app member relation, such as walk-in visitors or desk-entered payments. Therefore, member associations are optional or conditional in practice. Also, not every document in a collection is guaranteed to have every field listed in the schema inventory.

## Relationship to Firestore

The diagrams use conceptual entities for thesis readability. The data-model diagram shows actual collection and document paths. In particular, `users/{uid}` is the shared member profile location, but visit IDs and some visit fields differ between app-created and PHP-created records. The app stores schedule status as lowercase strings and uses `userId`; PHP can expose legacy fields such as `mid`, `slot` and `st`. These values are application-level links and conventions, not relational constraints.
