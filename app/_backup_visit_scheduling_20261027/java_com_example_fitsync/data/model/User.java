package com.example.fitsync.data.model;

import com.google.firebase.firestore.Exclude;

/**
 * Matches one document in Firestore: users/{uid}.
 * Firestore needs the empty constructor + getters/setters to convert the data into this class.
 *
 * Fields added in this update: memberId, phone, birthdate, gender,
 * region, province, city, barangay.
 */
public class User {
    private String memberId;      // e.g. "FS-A1B2C3D4" (shown as "ID" on the profile)
    private String firstName;
    private String lastName;
    private String email;
    private String phone;         // e.g. "09171234567"
    private String birthdate;     // stored as "yyyy-MM-dd" (e.g. "2002-03-15")
    private String gender;
    private String region;
    private String province;
    private String city;
    private String barangay;
    private String role;
    private String accountStatus;
    private String membershipType;   // plan name set by the admin website, e.g. "Monthly"
    private String membershipExp;    // "yyyy-MM-dd", set by the admin website
    // Optional, only present while a purchase waits for payment verification (see Membership.isRequestPending)
    private String membershipRequestStatus;   // e.g. "pending"
    private String membershipRequestPlan;     // plan name requested, e.g. "1 Month"
    private long createdAt;       // milliseconds, used for "Joined October, 2026"
    // Face check-in (read by the admin website)
    private String photoUrl;      // profile picture: "data:image/jpeg;base64,..." (or an https URL set elsewhere)
    private boolean faceConsent;  // "Allow face check-in" switch; missing in Firestore = false
    // Live attendance QR: 64 hex characters, created once by the app (see MemberQrCode). Never shown on screen.
    private String qrSecret;

    public User() { }

    public String getMemberId() { return memberId; }
    public void setMemberId(String memberId) { this.memberId = memberId; }

    public String getFirstName() { return firstName; }
    public void setFirstName(String firstName) { this.firstName = firstName; }

    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public String getBirthdate() { return birthdate; }
    public void setBirthdate(String birthdate) { this.birthdate = birthdate; }

    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }

    public String getRegion() { return region; }
    public void setRegion(String region) { this.region = region; }

    public String getProvince() { return province; }
    public void setProvince(String province) { this.province = province; }

    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }

    public String getBarangay() { return barangay; }
    public void setBarangay(String barangay) { this.barangay = barangay; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    public String getAccountStatus() { return accountStatus; }
    public void setAccountStatus(String accountStatus) { this.accountStatus = accountStatus; }

    public String getMembershipType() { return membershipType; }
    public void setMembershipType(String membershipType) { this.membershipType = membershipType; }

    public String getMembershipExp() { return membershipExp; }
    public void setMembershipExp(String membershipExp) { this.membershipExp = membershipExp; }

    public String getMembershipRequestStatus() { return membershipRequestStatus; }
    public void setMembershipRequestStatus(String value) { this.membershipRequestStatus = value; }

    public String getMembershipRequestPlan() { return membershipRequestPlan; }
    public void setMembershipRequestPlan(String value) { this.membershipRequestPlan = value; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public String getPhotoUrl() { return photoUrl; }
    public void setPhotoUrl(String photoUrl) { this.photoUrl = photoUrl; }

    public String getQrSecret() { return qrSecret; }
    public void setQrSecret(String qrSecret) { this.qrSecret = qrSecret; }

    public boolean isFaceConsent() { return faceConsent; }
    public void setFaceConsent(boolean faceConsent) { this.faceConsent = faceConsent; }

    /** Not a Firestore field - @Exclude keeps it from ever being saved. */
    @Exclude
    public String getFullName() {
        String first = firstName == null ? "" : firstName;
        String last = lastName == null ? "" : lastName;
        return (first + " " + last).trim();
    }
}