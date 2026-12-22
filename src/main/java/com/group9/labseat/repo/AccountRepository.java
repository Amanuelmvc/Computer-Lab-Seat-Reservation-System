package com.group9.labseat.repo;

import java.util.List;

/** Storage seam for accounts, so PostgreSQL or a REST client can replace SQLite. */
public interface AccountRepository {

    List<UserRecord> findAll() throws Exception;

    void upsert(UserRecord user) throws Exception;

    void delete(String id) throws Exception;
}
