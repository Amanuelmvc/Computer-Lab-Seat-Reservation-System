package com.group9.labseat;


import java.util.ArrayList;
import java.util.List;

public abstract class User {
    private final String id;
    private final String name;
    private String credentialHash;
    private boolean active = true;
    private boolean mustChangePassword;
    private List<String> recoveryCodeHashes = new ArrayList<>();

    protected User(String id, String name, String credentialHash) {
        this.id = id;
        this.name = name;
        this.credentialHash = credentialHash;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public boolean isActive() {
        return active;
    }

    /** True after an administrator reset or a recovery-code sign-in. */
    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    String getCredentialHash() {
        return credentialHash;
    }

    List<String> getRecoveryCodeHashes() {
        return recoveryCodeHashes;
    }

    public abstract String getRole();

    void setActive(boolean active) {
        this.active = active;
    }

    void setCredentialHash(String credentialHash) {
        this.credentialHash = credentialHash;
    }

    void setMustChangePassword(boolean mustChangePassword) {
        this.mustChangePassword = mustChangePassword;
    }

    void setRecoveryCodeHashes(List<String> recoveryCodeHashes) {
        this.recoveryCodeHashes = recoveryCodeHashes == null
                ? new ArrayList<>() : new ArrayList<>(recoveryCodeHashes);
    }
}
