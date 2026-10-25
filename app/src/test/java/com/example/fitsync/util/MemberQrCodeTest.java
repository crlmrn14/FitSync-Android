package com.example.fitsync.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The live QR text must match includes/memberqr.php on the admin website. */
public class MemberQrCodeTest {

    private static final String SECRET =
            "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f";

    @Test
    public void payloadHasTheAgreedShape() {
        String text = MemberQrCode.payload("FS-A1B2C3D4", SECRET, 1_800_000_000L);
        assertTrue(text, text.matches("^FSQ1\\.FS-A1B2C3D4\\.60000000\\.[0-9a-f]{20}$"));
    }

    @Test
    public void sameWindowSameCode_nextWindowNewCode() {
        String a = MemberQrCode.payload("FS-A1B2C3D4", SECRET, 1_800_000_000L);
        String b = MemberQrCode.payload("FS-A1B2C3D4", SECRET, 1_800_000_029L);
        String c = MemberQrCode.payload("FS-A1B2C3D4", SECRET, 1_800_000_030L);
        assertEquals(a, b);
        assertNotEquals(a, c);
    }

    @Test
    public void knownSignatureMatchesTheWebsite() {
        // Same value as: substr(hash_hmac('sha256', 'FS-A1B2C3D4.60000000', hex2bin(SECRET)), 0, 20) in PHP
        assertEquals("46bfe6151644b4bed48e", MemberQrCode.signature("FS-A1B2C3D4", 60000000L, SECRET));
    }

    @Test
    public void countdownAndWindow() {
        assertEquals(30, MemberQrCode.secondsLeft(1_800_000_000L));
        assertEquals(1, MemberQrCode.secondsLeft(1_800_000_029L));
        assertEquals(60000000L, MemberQrCode.stepAt(1_800_000_029L));
    }

    @Test
    public void rejectsBadInput() {
        assertNull(MemberQrCode.payload("FS-A1B2C3D4", "too-short", 1_800_000_000L));
        assertNull(MemberQrCode.payload("not-an-id", SECRET, 1_800_000_000L));
        assertNull(MemberQrCode.memberIdIn("FS-A1B2C3D4"));
        assertEquals("FS-A1B2C3D4", MemberQrCode.memberIdIn(MemberQrCode.payload("fs-a1b2c3d4", SECRET, 5L)));
        assertTrue(MemberQrCode.isValidSecret(MemberQrCode.newSecret()));
    }
}
