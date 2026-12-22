/**
 * Outcome of a sign-in attempt. The status explains why a sign-in did not
 * succeed, so the program can show a useful message without telling a caller
 * anything about an account before the password has been checked.
 */
package com.group9.labseat;


public final class LoginResult {
    public enum Status {
        SUCCESS,
        UNKNOWN_ID,
        WRONG_PASSWORD,
        INACTIVE_ACCOUNT,
        LOCKED
    }

    private final Status status;
    private final User user;
    private final String message;

    private LoginResult(Status status, User user, String message) {
        this.status = status;
        this.user = user;
        this.message = message;
    }

    public static LoginResult success(User user) {
        return new LoginResult(Status.SUCCESS, user, null);
    }

    public static LoginResult unknownId() {
        return new LoginResult(Status.UNKNOWN_ID, null, null);
    }

    public static LoginResult wrongPassword() {
        return new LoginResult(Status.WRONG_PASSWORD, null, null);
    }

    public static LoginResult inactiveAccount(User user) {
        return new LoginResult(Status.INACTIVE_ACCOUNT, user, null);
    }

    public static LoginResult locked(long secondsRemaining) {
        long minutes = Math.max(1, Math.round(secondsRemaining / 60.0));
        return new LoginResult(Status.LOCKED, null,
                "Too many failed sign-ins. Try again in about " + minutes + " minute"
                        + (minutes == 1 ? "" : "s") + ".");
    }

    public Status getStatus() {
        return status;
    }

    public User getUser() {
        return user;
    }

    /** Extra explanation for statuses such as LOCKED; null otherwise. */
    public String getMessage() {
        return message;
    }

    public boolean isSuccess() {
        return status == Status.SUCCESS;
    }

    /** True when the signed-in user must set a new password before continuing. */
    public boolean needsPasswordChange() {
        return user != null && user.isMustChangePassword();
    }
}
