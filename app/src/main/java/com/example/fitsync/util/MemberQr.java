package com.example.fitsync.util;

import android.content.Context;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import com.example.fitsync.R;
import com.example.fitsync.data.AuthRepository;
import com.example.fitsync.data.model.User;
import com.example.fitsync.ui.membership.MembershipPurchaseActivity;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.zxing.WriterException;

/**
 * Fills the "Attendance QR" block (layout view_member_qr) for the logged-in member.
 *
 * The QR is a LIVE code (see MemberQrCode): member ID + 30-second time window + signature. It is redrawn
 * every 30 seconds and shows a countdown, so a screenshot stops working at the front desk.
 * An expired member keeps the live QR, with the end date and a Renew button under it. The front desk
 * still determines whether a scan can check the member in. Members without a plan and inactive members
 * see the locked panel instead.
 * The first time, the member's QR secret is created and saved to users/{uid}.qrSecret.
 */
public final class MemberQr {

    private MemberQr() { }

    public static void bind(View root, User user) {
        bind(root, user, false);
    }

    public static void bindCard(View root, User user) {
        bind(root, user, true);
    }

    private static void bind(View root, User user, boolean membershipCard) {
        Context context = root.getContext();
        View activeGroup = root.findViewById(R.id.qrActiveGroup);
        View lockedGroup = root.findViewById(R.id.qrLockedGroup);
        ImageView image = root.findViewById(R.id.memberQrImage);
        TextView statusText = root.findViewById(R.id.qrStatusText);
        TextView lockedTitle = root.findViewById(R.id.qrLockedTitle);
        TextView lockedText = root.findViewById(R.id.qrLockedText);

        stopTicker(root);   // a new bind replaces any running countdown

        FirebaseUser firebaseUser = FirebaseAuth.getInstance().getCurrentUser();
        String uid = firebaseUser == null ? null : firebaseUser.getUid();
        String memberId = Membership.memberIdFor(user.getMemberId(), uid);
        Membership.Status status = Membership.statusOf(user.getAccountStatus(), user.getMembershipExp());
        String secret = user.getQrSecret();
        boolean expired = status == Membership.Status.EXPIRED;
        if (membershipCard) bindCardDetails(root, user, memberId, status);

        if (status == Membership.Status.ACTIVE || expired) {
            if (memberId == null) {
                showLocked(activeGroup, lockedGroup, image, lockedTitle, lockedText,
                        context.getString(R.string.qr_error_title), context.getString(R.string.qr_error_body));
                return;
            }
            if (!MemberQrCode.isValidSecret(secret)) {
                // First time: create the secret, save it, then draw the code once Firestore has it.
                showLocked(activeGroup, lockedGroup, image, lockedTitle, lockedText,
                        context.getString(R.string.qr_setup_title), context.getString(R.string.qr_setup_body));
                createSecret(root, user, membershipCard);
                return;
            }
            String planLine = "";
            if (!membershipCard && !expired) {
                String plan = user.getMembershipType() == null || user.getMembershipType().trim().isEmpty()
                        ? context.getString(R.string.qr_status_active) : user.getMembershipType().trim();
                planLine = context.getString(R.string.qr_active_line, plan,
                        DateHelper.isoToReadable(user.getMembershipExp().trim()));
            }
            if (!draw(context, image, statusText, memberId, secret, planLine)) {
                showLocked(activeGroup, lockedGroup, image, lockedTitle, lockedText,
                        context.getString(R.string.qr_error_title), context.getString(R.string.qr_error_body));
                return;
            }
            TextView caption = root.findViewById(R.id.qrCaption);
            caption.setText(expired ? R.string.qr_expired_caption : R.string.qr_caption);
            bindRenewal(root, user, expired);
            activeGroup.setVisibility(View.VISIBLE);
            lockedGroup.setVisibility(View.GONE);
            startTicker(root, context, image, statusText, memberId, secret, planLine);
            return;
        }

        String title;
        String body;
        switch (status) {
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

    /** End date and Renew button, shown only with an expired member's QR. */
    private static void bindRenewal(View root, User user, boolean expired) {
        Context context = root.getContext();
        TextView date = root.findViewById(R.id.qrExpiredDate);
        View renew = root.findViewById(R.id.qrRenewButton);
        date.setVisibility(expired ? View.VISIBLE : View.GONE);
        renew.setVisibility(expired ? View.VISIBLE : View.GONE);
        if (!expired) return;
        date.setText(context.getString(R.string.qr_expired_on,
                DateHelper.isoToReadable(user.getMembershipExp().trim())));
        renew.setOnClickListener(v ->
                context.startActivity(MembershipPurchaseActivity.intent(context, null)));
    }

    private static void bindCardDetails(View root, User user, String memberId, Membership.Status status) {
        Context context = root.getContext();
        TextView name = root.findViewById(R.id.qrCardName);
        TextView id = root.findViewById(R.id.qrCardMemberId);
        TextView membershipStatus = root.findViewById(R.id.qrCardStatus);
        TextView expiration = root.findViewById(R.id.qrCardExpiration);

        String fullName = user.getFullName();
        name.setText(fullName.isEmpty() ? context.getString(R.string.hdr_member) : fullName);
        id.setVisibility(memberId == null ? View.GONE : View.VISIBLE);
        if (memberId != null) id.setText(context.getString(R.string.qr_card_member_id, memberId));

        int statusLabel = R.string.qr_none_title;
        int statusColor = R.color.fs_muted;
        switch (status) {
            case ACTIVE:
                statusLabel = R.string.qr_status_active;
                statusColor = R.color.fs_ok;
                break;
            case EXPIRED:
                statusLabel = R.string.qr_expired_title;
                statusColor = R.color.fs_yellow;
                break;
            case INACTIVE:
                statusLabel = R.string.qr_inactive_title;
                break;
        }
        membershipStatus.setText(statusLabel);
        membershipStatus.setTextColor(context.getColor(statusColor));

        String expiry = user.getMembershipExp() == null ? "" : user.getMembershipExp().trim();
        String readableExpiry = DateHelper.isoToReadable(expiry);
        boolean hasExpiration = !readableExpiry.equals(expiry);
        expiration.setVisibility(hasExpiration ? View.VISIBLE : View.GONE);
        if (hasExpiration) expiration.setText(context.getString(R.string.qr_card_expiration, readableExpiry));

        root.findViewById(R.id.qrCardDetails).setVisibility(View.VISIBLE);
    }

    /** Draws the code for the current 30-second window (only when the window changed) and the countdown. */
    private static boolean draw(Context context, ImageView image, TextView statusText,
                                String memberId, String secret, String planLine) {
        long now = System.currentTimeMillis() / 1000L;
        String text = MemberQrCode.payload(memberId, secret, now);
        if (text == null) return false;
        try {
            if (!text.equals(image.getTag())) {
                image.setImageBitmap(QrCodes.encode(text, 720));
                image.setTag(text);
            }
        } catch (WriterException e) {
            return false;
        }
        String countdown = context.getString(R.string.qr_refresh_in, MemberQrCode.secondsLeft(now));
        statusText.setText(planLine.isEmpty() ? countdown : planLine + "\n" + countdown);
        return true;
    }

    private static void startTicker(View root, Context context, ImageView image, TextView statusText,
                                    String memberId, String secret, String planLine) {
        Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (root.getTag(R.id.memberQrTicker) != this) return;   // replaced or stopped
                if (!root.isAttachedToWindow()) {                       // screen closed
                    root.setTag(R.id.memberQrTicker, null);
                    return;
                }
                draw(context, image, statusText, memberId, secret, planLine);
                root.postDelayed(this, 1000);
            }
        };
        root.setTag(R.id.memberQrTicker, tick);
        root.postDelayed(tick, 1000);
    }

    private static void stopTicker(View root) {
        Object old = root.getTag(R.id.memberQrTicker);
        if (old instanceof Runnable) root.removeCallbacks((Runnable) old);
        root.setTag(R.id.memberQrTicker, null);
    }

    /** Saves a new users/{uid}.qrSecret once, then binds again with it. */
    private static void createSecret(View root, User user, boolean membershipCard) {
        if (Boolean.TRUE.equals(root.getTag(R.id.memberQrSaving))) return;   // already saving
        root.setTag(R.id.memberQrSaving, Boolean.TRUE);
        String secret = MemberQrCode.newSecret();
        new AuthRepository().saveQrSecret(secret, new AuthRepository.ResultCallback() {
            @Override
            public void onSuccess() {
                root.setTag(R.id.memberQrSaving, null);
                user.setQrSecret(secret);
                if (root.isAttachedToWindow()) bind(root, user, membershipCard);
            }

            @Override
            public void onError(String message) {
                root.setTag(R.id.memberQrSaving, null);
                if (!root.isAttachedToWindow()) return;
                Context context = root.getContext();
                ((TextView) root.findViewById(R.id.qrLockedTitle)).setText(R.string.qr_error_title);
                ((TextView) root.findViewById(R.id.qrLockedText))
                        .setText(context.getString(R.string.qr_setup_error));
            }
        });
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
