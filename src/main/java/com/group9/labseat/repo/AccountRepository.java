package com.group9.labseat.repo;

import java.util.List;

/** Storage seam for accounts, so PostgreSQL, a REST client or any other backend can replace the embedded store. */
public interface AccountRepository {

    List<UserRecord> findAll() throws Exception;

    void upsert(UserRecord user) throws Exception;

    void delete(String id) throws Exception;
}
