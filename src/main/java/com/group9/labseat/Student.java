package com.group9.labseat;


public class Student extends User {
    public Student(String id, String name, String credentialHash) {
        super(id, name, credentialHash);
    }

    @Override
    public String getRole() {
        return "STUDENT";
    }
}