package com.group9.labseat.repo;

/** One line of the immutable administrator audit log. */
public record AuditRecord(long id, String actor, String action, String detail, long atMs) {
}
