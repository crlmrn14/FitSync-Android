package com.example.fitsync.ui.attendance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.os.SystemClock;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.fitsync.R;
import com.example.fitsync.data.model.User;
import com.example.fitsync.util.MemberQr;
import com.example.fitsync.util.MemberQrCode;
import com.google.firebase.auth.FirebaseAuth;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class MembershipCardTest {
    private static final String MEMBER_ID = "FS-A1B2C3D4";
    private static final String SECRET =
            "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f";

    @Test
    public void activeCardUpdatesItsQrAndShowsTheCurrentCodeWhenReopened() {
        User user = member("2099-01-10", SECRET);
        String updatedCode;
        try (ActivityScenario<AttendanceActivity> screen = ActivityScenario.launch(AttendanceActivity.class)) {
            screen.onActivity(activity -> {
                View panel = showCard(activity, user);
                assertEquals("Alex Reyes", text(panel, R.id.qrCardName));
                assertEquals(activity.getString(R.string.qr_card_member_id, MEMBER_ID),
                        text(panel, R.id.qrCardMemberId));
                assertEquals(activity.getString(R.string.qr_status_active), text(panel, R.id.qrCardStatus));
                assertEquals(activity.getString(R.string.qr_card_expiration, "January 10, 2099"),
                        text(panel, R.id.qrCardExpiration));
                assertEquals(activity.getString(R.string.qr_caption), text(panel, R.id.qrCaption));
                assertEquals(View.GONE, panel.findViewById(R.id.qrExpiredDate).getVisibility());
                assertEquals(View.GONE, panel.findViewById(R.id.qrRenewButton).getVisibility());
            });

            String firstCode = displayedCode(screen);
            long deadline = SystemClock.elapsedRealtime() + 33_000;
            do {
                SystemClock.sleep(250);
                updatedCode = displayedCode(screen);
            } while (firstCode.equals(updatedCode) && SystemClock.elapsedRealtime() < deadline);
            assertNotEquals(firstCode, updatedCode);
        }

        try (ActivityScenario<AttendanceActivity> screen = ActivityScenario.launch(AttendanceActivity.class)) {
            screen.onActivity(activity -> {
                View panel = showCard(activity, user);
                long now = System.currentTimeMillis() / 1000L;
                String code = displayedCode(panel);
                // The wall clock may cross a QR boundary between binding and checking.
                assertTrue(code.equals(MemberQrCode.payload(MEMBER_ID, SECRET, now))
                        || code.equals(MemberQrCode.payload(MEMBER_ID, SECRET, now - 1)));
            });
        }
    }

    @Test
    public void expiredCardKeepsItsQrAndShowsHowToRenew() {
        try (ActivityScenario<AttendanceActivity> screen = ActivityScenario.launch(AttendanceActivity.class)) {
            screen.onActivity(activity -> {
                View panel = showCard(activity, member("2020-01-10", SECRET));
                assertEquals(activity.getString(R.string.qr_expired_title), text(panel, R.id.qrCardStatus));
                assertExpiredQr(activity, panel);
            });
        }
    }

    @Test
    public void expiredProfileShowsTheSameQrAndRenewButton() {
        try (ActivityScenario<AttendanceActivity> screen = ActivityScenario.launch(AttendanceActivity.class)) {
            screen.onActivity(activity ->
                    assertExpiredQr(activity, showProfile(activity, member("2020-01-10", SECRET))));
        }
    }

    @Test
    public void membersWithoutAPlanAndInactiveMembersStayLocked() {
        try (ActivityScenario<AttendanceActivity> screen = ActivityScenario.launch(AttendanceActivity.class)) {
            screen.onActivity(activity -> {
                User inactive = member("2020-01-10", SECRET);
                inactive.setAccountStatus("inactive");
                String noPlanTitle = activity.getString(R.string.qr_none_title);
                String inactiveTitle = activity.getString(R.string.qr_inactive_title);
                assertLocked(showCard(activity, member(null, SECRET)), noPlanTitle);
                assertLocked(showProfile(activity, member(null, SECRET)), noPlanTitle);
                assertLocked(showCard(activity, inactive), inactiveTitle);
                assertLocked(showProfile(activity, inactive), inactiveTitle);
            });
        }
    }

    @Test
    public void expiredMemberWithoutAQrSecretGoesThroughSetup() {
        // Signed in, this would save a real secret to the live database. Signed out, the save fails at once.
        assumeTrue(FirebaseAuth.getInstance().getCurrentUser() == null);
        try (ActivityScenario<AttendanceActivity> screen = ActivityScenario.launch(AttendanceActivity.class)) {
            screen.onActivity(activity -> {
                View panel = showCard(activity, member("2020-01-10", null));
                assertEquals(View.VISIBLE, panel.findViewById(R.id.qrCardDetails).getVisibility());
                assertLocked(panel, activity.getString(R.string.qr_error_title));
                assertEquals(activity.getString(R.string.qr_setup_error), text(panel, R.id.qrLockedText));
            });
        }
    }

    private static void assertExpiredQr(AttendanceActivity activity, View panel) {
        assertEquals(View.VISIBLE, panel.findViewById(R.id.qrActiveGroup).getVisibility());
        assertEquals(View.GONE, panel.findViewById(R.id.qrLockedGroup).getVisibility());
        assertEquals(MEMBER_ID, MemberQrCode.memberIdIn(displayedCode(panel)));
        assertEquals(View.VISIBLE, panel.findViewById(R.id.qrExpiredDate).getVisibility());
        assertEquals(activity.getString(R.string.qr_expired_on, "January 10, 2020"),
                text(panel, R.id.qrExpiredDate));
        assertEquals(activity.getString(R.string.qr_expired_caption), text(panel, R.id.qrCaption));
        View renew = panel.findViewById(R.id.qrRenewButton);
        assertEquals(View.VISIBLE, renew.getVisibility());
        assertTrue(renew.hasOnClickListeners());
    }

    private static void assertLocked(View panel, String title) {
        assertEquals(View.GONE, panel.findViewById(R.id.qrActiveGroup).getVisibility());
        assertEquals(View.VISIBLE, panel.findViewById(R.id.qrLockedGroup).getVisibility());
        assertEquals(title, text(panel, R.id.qrLockedTitle));
        assertNull(((ImageView) panel.findViewById(R.id.memberQrImage)).getDrawable());
    }

    private static User member(String expiration, String secret) {
        User user = new User();
        user.setFirstName("Alex");
        user.setLastName("Reyes");
        user.setMemberId(MEMBER_ID);
        user.setAccountStatus("active");
        user.setMembershipExp(expiration);
        user.setQrSecret(secret);
        return user;
    }

    private static View showCard(AttendanceActivity activity, User user) {
        // Use a fresh layout for the fixture so live Firebase data cannot replace it.
        activity.setContentView(R.layout.activity_attendance);
        View panel = activity.findViewById(R.id.myQrPanel);
        panel.findViewById(R.id.myQrStatusText).setVisibility(View.GONE);
        MemberQr.bindCard(panel, user);
        return panel;
    }

    private static View showProfile(AttendanceActivity activity, User user) {
        activity.setContentView(R.layout.fragment_profile);
        View profile = activity.findViewById(android.R.id.content);
        MemberQr.bind(profile, user);
        return profile;
    }

    private static String displayedCode(ActivityScenario<AttendanceActivity> screen) {
        AtomicReference<String> code = new AtomicReference<>();
        screen.onActivity(activity -> code.set(displayedCode(activity.findViewById(R.id.myQrPanel))));
        return code.get();
    }

    private static String displayedCode(View panel) {
        ImageView image = panel.findViewById(R.id.memberQrImage);
        assertNotNull(image.getDrawable());
        return (String) image.getTag();
    }

    private static String text(View panel, int id) {
        return ((TextView) panel.findViewById(id)).getText().toString();
    }
}
