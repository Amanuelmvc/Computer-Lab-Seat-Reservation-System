package com.group9.labseat.repo;

import java.util.List;

/** Storage seam for the audit log, notifications, strikes and the waitlist. */
public interface ScheduleRepository {

    void appendAudit(String actor, String action, String detail, long atMs) throws Exception;

    List<AuditRecord> findAudit() throws Exception;

    void appendNotification(String userId, String message, long atMs) throws Exception;

    List<NotificationRecord> findNotifications(String userId) throws Exception;

    void markNotificationRead(long id) throws Exception;

    void insertStrike(String studentId, long atMs, String reason) throws Exception;

    List<StrikeRecord> findStrikes() throws Exception;

    void waiveStrikes(String studentId) throws Exception;

    void insertWaitlist(WaitlistRecord entry) throws Exception;

    List<WaitlistRecord> findWaitlist() throws Exception;

    void updateWaitlist(WaitlistRecord entry) throws Exception;

    void insertBlock(String labId, String reason, boolean weekly, String day,
            Integer startMinute, Integer endMinute, Long startMs, Long endMs) throws Exception;

    List<BlockRecord> findBlocks() throws Exception;

    void deleteBlock(long id) throws Exception;
}
