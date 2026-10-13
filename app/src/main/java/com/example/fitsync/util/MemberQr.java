package com.example.fitsync.util;

import android.content.Context;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import com.example.fitsync.R;
import com.example.fitsync.data.model.User;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.zxing.WriterException;

/**
 * Fills the "Attendance QR" block (layout view_member_qr) for the logged-in member.
 * The QR text is exactly the member ID the admin website scans (for example FS-A1B2C3D4).
 * The QR is only shown when the membership is active; otherwise a message is shown instead.
 */
public final class MemberQr {

    private MemberQr() { }

    public static void bind(View root, User user) {
        Context context = root.getContext();
        View activeGroup = root.findViewById(R.id.qrActiveGroup);
        View lockedGroup = root.findViewById(R.id.qrLockedGroup);
        ImageView image = root.findViewById(R.id.memberQrImage);
        TextView statusText = root.findViewById(R.id.qrStatusText);
        TextView lockedTitle = root.findViewById(R.id.qrLockedTitle);
        TextView lockedText = root.findViewById(R.id.qrLockedText);

        FirebaseUser firebaseUser = FirebaseAuth.getInstance().getCurrentUser();
        String uid = firebaseUser == null ? null : firebaseUser.getUid();
        String memberId = Membership.memberIdFor(user.getMemberId(), uid);
        Membership.Status status = Membership.statusOf(user.getAccountStatus(), user.getMembershipExp());

        if (status == Membership.Status.ACTIVE) {
            if (memberId == null) {
                showLocked(activeGroup, lockedGroup, image, lockedTitle, lockedText,
                        context.getString(R.string.qr_error_title), context.getString(R.string.qr_error_body));
                return;
            }
            try {
                if (!memberId.equals(image.getTag())) {            // only redraw when the ID changes
                    image.setImageBitmap(QrCodes.encode(memberId, 720));
                    image.setTag(memberId);
                }
            } catch (WriterException e) {
                showLocked(activeGroup, lockedGroup, image, lockedTitle, lockedText,
                        context.getString(R.string.qr_error_title), context.getString(R.string.qr_error_body));
                return;
            }
            String plan = user.getMembershipType() == null || user.getMembershipType().trim().isEmpty()
                    ? context.getString(R.string.qr_status_active) : user.getMembershipType().trim();
            statusText.setText(context.getString(R.string.qr_active_line, plan,
                    DateHelper.isoToReadable(user.getMembershipExp().trim())));
            activeGroup.setVisibility(View.VISIBLE);
            lockedGroup.setVisibility(View.GONE);
            return;
        }

        String title;
        String body;
        switch (status) {
            case EXPIRED:
                title = context.getString(R.string.qr_expired_title);
                body = context.getString(R.string.qr_expired_body,
                        DateHelper.isoToReadable(user.getMembershipExp().trim()));
                break;
            case INACTIVE:
                title = context.getString(R.string.qr_inactive_title);
                body = context.getString(R.string.qr_inactive_body);
                break;
            default: // NO_PLAN
                title = context.getString(R.string.qr_none_title);
                body = context.getString(R.string.qr_none_body);
                break;
        }
        showLocked(activeGroup, lockedGroup, image, lockedTitle, lockedText, title, body);
    }

    private static void showLocked(View activeGroup, View lockedGroup, ImageView image,
                                   TextView title, TextView body, String titleText, String bodyText) {
        image.setImageDrawable(null);     // never keep an old QR in memory while locked
        image.setTag(null);
        title.setText(titleText);
        body.setText(bodyText);
        activeGroup.setVisibility(View.GONE);
        lockedGroup.setVisibility(View.VISIBLE);
    }
}
