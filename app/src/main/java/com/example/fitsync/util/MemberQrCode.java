package com.example.fitsync.util;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The text inside the member's attendance QR. It changes every 30 seconds, so a screenshot or photo
 * of an old code stops working.
 *
 *   FSQ1.{memberId}.{step}.{signature}
 *     memberId   e.g. FS-A1B2C3D4 (the same ID the front desk looks up)
 *     step       unix seconds / 30, i.e. which 30-second window the code belongs to
 *     signature  first 20 hex characters of HMAC-SHA256(secret, memberId + "." + step)
 *
 * The secret is 32 random bytes (64 hex characters) saved once in users/{uid}.qrSecret. Only the member
 * (Firestore rules) and the admin website (service account) can read it. The website recomputes the
 * signature, accepts the current window and the one before it (small clock differences between the phone
 * and the server), and refuses a code that was already used (users/{uid}.qrLastStep).
 *
 * MUST match includes/memberqr.php on the admin website.
 */
public final class MemberQrCode {

    public static final String PREFIX = "FSQ1";
    public static final int STEP_SECONDS = 30;
    private static final int SIGNATURE_CHARS = 20;
    private static final Pattern SECRET = Pattern.compile("^[0-9a-f]{64}$");
    private static final Pattern PAYLOAD = Pattern.compile(
            "^FSQ1\\.(FS-(?:[A-Z0-9]{8}|\\d{4}-\\d{3,6}))\\.(\\d{1,10})\\.([0-9a-f]{20})$");

    private MemberQrCode() { }

    /** A new random secret: 64 lowercase hex characters. */
    public static String newSecret() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return toHex(bytes);
    }

    public static boolean isValidSecret(String secret) {
        return secret != null && SECRET.matcher(secret).matches();
    }

    /** Which 30-second window a moment (unix seconds) falls in. */
    public static long stepAt(long epochSeconds) {
        return Math.floorDiv(epochSeconds, (long) STEP_SECONDS);
    }

    /** Seconds until the code shown at epochSeconds is replaced (1..30). */
    public static int secondsLeft(long epochSeconds) {
        return STEP_SECONDS - (int) Math.floorMod(epochSeconds, (long) STEP_SECONDS);
    }

    /** The QR text for this member at this moment, or null if the ID or secret is not valid. */
    public static String payload(String memberId, String secretHex, long epochSeconds) {
        if (memberId == null || !isValidSecret(secretHex)) return null;
        String id = memberId.trim().toUpperCase(Locale.ROOT);
        long step = stepAt(epochSeconds);
        String signature = signature(id, step, secretHex);
        String text = PREFIX + "." + id + "." + step + "." + signature;
        return PAYLOAD.matcher(text).matches() ? text : null;
    }

    /** The member ID inside a FitSync QR, or null when the text is not one. Does not check the signature. */
    public static String memberIdIn(String text) {
        if (text == null) return null;
        Matcher m = PAYLOAD.matcher(text.trim());
        return m.matches() ? m.group(1) : null;
    }

    static String signature(String memberId, long step, String secretHex) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(fromHex(secretHex), "HmacSHA256"));
            byte[] digest = mac.doFinal((memberId + "." + step).getBytes(StandardCharsets.UTF_8));
            return toHex(digest).substring(0, SIGNATURE_CHARS);
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 is not available", e);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) out.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return out.toString();
    }

    private static byte[] fromHex(String hex) {
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
        }
        return out;
    }
}
