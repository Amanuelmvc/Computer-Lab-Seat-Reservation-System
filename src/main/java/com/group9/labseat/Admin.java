package com.group9.labseat;


public class Admin extends User {
    public Admin(String id, String name, String credentialHash) {
        super(id, name, credentialHash);
    }

    @Override
    public String getRole() {
        return "ADMIN";
    }
}