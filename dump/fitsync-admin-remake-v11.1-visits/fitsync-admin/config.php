<?php
/**
 * FitSync Admin - configuration
 * Fill these in from your Firebase console (see README.md).
 * Keep this file private. Never commit real keys to Git.
 */
return [
    // Service account JSON (Project settings > Service accounts > Generate new private key).
    // BEST PRACTICE: store it OUTSIDE the web root, e.g. 'C:/secrets/fitsync-sa.json' or '/etc/fitsync/sa.json'.
    'service_account' => __DIR__ . '/fitsync-0067-firebase-adminsdk-fbsvc-058ddc8daf.json',

    // Which database the app uses: 'firestore' (Cloud Firestore) or 'rtdb' (Realtime Database).
    'database' => 'firestore',
    // 'firestore_database' => '(default)',   // only if you created a named Firestore database

    // Realtime Database URL - only needed for 'rtdb', or to run scripts/migrate-to-firestore.php
    'database_url' => 'https://fitsync-admin-11148-default-rtdb.asia-southeast1.firebasedatabase.app',

    // Web API key of the SAME Firebase project the Android app uses (fitsync-0067).
    // The service account JSON above must come from that same project too.
    'web_api_key' => 'AIzaSyDOM58tTODawzKJ5iesgfAN8l5eOJfSpkU',

    // Who may sign in, and their role.
    //   'admin' = everything (delete members, capacity, open/close, broadcasts, audit log)
    //   'staff' = front desk (view/add/edit members, schedule visits, check-ins, notices to individuals)
    // The account must also exist in Firebase Authentication.
    'admin_emails' => [
        'brightfitness69@gmail.com'     => 'admin',
        'frontdesk@brightfitness.com' => 'staff',
    ],

    // ---- Security ----
    'force_https'          => true,   // redirect http -> https (localhost is exempt)
    'allowed_hosts'        => [],     // e.g. ['admin.brightfitness.com']; recommended in production
    'trust_proxy'          => false,  // true only if behind a trusted reverse proxy / load balancer
    'session_idle_minutes' => 30,     // sign out after this much inactivity
    'session_max_hours'    => 8,      // hard limit even if active
    'max_login_attempts'   => 5,      // failed sign-ins before lockout (per IP and per email)
    'lockout_minutes'      => 5,
    'app_url'              => '',     // full address of this admin folder, e.g. 'https://admin.brightfitness.com/'. Used in the "Tap Yes" approval email. Recommended.

    // ---- 2-step verification (email code at sign-in) ----
    'twofa_enabled'    => true,    // false = password only (not recommended)
    'twofa_trust_days' => 30,      // "Trust this device" length
    'twofa_dev_log'    => false,   // true + running on localhost = also write the code to the PHP error log (testing only)

    // Outgoing email for the verification codes. For Gmail: create an App Password
    // (Google Account > Security > 2-Step Verification > App passwords) and paste it as 'pass'.
    'mail' => [
        'host'      => 'smtp.gmail.com',
        'port'      => 587,
        'secure'    => 'tls',                 // 'tls' (port 587) or 'ssl' (port 465)
        'user'      => 'brightfitness69@gmail.com',                    // e.g. yourgym@gmail.com
        'pass'      => 'hffoyritufliuzrf',                    // the 16-character app password
        'from'      => '',                    // leave empty to use 'user'
        'from_name' => 'FitSync Admin',
    ],

    // Auto-confirm of TEST (mock = true) app payments by api_confirm.php. MUST stay false on the live site.
    // Local DEMO copy only: it needs its own demo Firebase project (never the live one). There, set
    //   'auto_confirm_mock'         => true,
    //   'auto_confirm_mock_project' => '<project_id of the demo service account JSON>',
    // api_confirm.php auto-confirms only when BOTH are set and the project_id matches, so a copy of the demo
    // config that ends up on the live site does nothing.
    'auto_confirm_mock' => false,
    // 'auto_confirm_mock_project' => 'your-demo-project-id',

    'gym_name'  => 'Bright Fitness',
    'gym_area'  => 'Main Floor',
    'timezone'  => 'Asia/Manila',

    // Visit slots: each clock hour is one slot (a 10:20 visit counts in 10:00 - 10:59 AM).
    // MUST match util/VisitSlots.java in the Android app (CAPACITY and the opening hours).
    'visit_slots' => [
        'capacity' => 40,        // places per hour
        'weekday'  => [6, 22],   // Mon-Fri: first bookable hour 6 AM, closes 10 PM (last slot 9:00 - 9:59 PM)
        'weekend'  => [8, 18],   // Sat-Sun: 8 AM - 6 PM
    ],

    // Old fixed time list - only used by seed.php for demo data now.
    'slots' => ['6:00 AM', '8:00 AM', '10:00 AM', '4:00 PM', '6:00 PM', '8:00 PM'],

    // Fallback only: membership plans now come from the Gym rates on the Rates page.
    'plans' => ['Monthly Pass', 'Quarterly Pass', 'Annual Pass', 'Day Pass'],
];
