package com.group9.labseat;


public abstract class User {
    private final String id;
    private final String name;
    private String credentialHash;
    private boolean active = true;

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

    String getCredentialHash() {
        return credentialHash;
    }

    public abstract String getRole();

    void setActive(boolean active) {
        this.active = active;
    }

    void setCredentialHash(String credentialHash) {
        this.credentialHash = credentialHash;
    }
}
