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
        INACTIVE_ACCOUNT
    }

    private final Status status;
    private final User user;

    private LoginResult(Status status, User user) {
        this.status = status;
        this.user = user;
    }

    public static LoginResult success(User user) {
        return new LoginResult(Status.SUCCESS, user);
    }

    public static LoginResult unknownId() {
        return new LoginResult(Status.UNKNOWN_ID, null);
    }

    public static LoginResult wrongPassword() {
        return new LoginResult(Status.WRONG_PASSWORD, null);
    }

    public static LoginResult inactiveAccount(User user) {
        return new LoginResult(Status.INACTIVE_ACCOUNT, user);
    }

    public Status getStatus() {
        return status;
    }

    public User getUser() {
        return user;
    }

    public boolean isSuccess() {
        return status == Status.SUCCESS;
    }
}
