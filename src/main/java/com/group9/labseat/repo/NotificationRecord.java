package com.group9.labseat.repo;

/** One in-app notification for one user. */
public record NotificationRecord(long id, String userId, String message, long atMs,
        boolean read) {
}
