package com.group9.labseat.repo;

import java.util.List;

/** Persisted view of one account, shared by every storage implementation. */
public record UserRecord(String role, String id, String name, String credentialHash,
        boolean active, boolean mustChangePassword, List<String> recoveryHashes) {
}
