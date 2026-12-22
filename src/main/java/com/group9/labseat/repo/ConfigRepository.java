package com.group9.labseat.repo;

/** Storage seam for small configuration values (booking policy limits). */
public interface ConfigRepository {

    String getConfig(String key) throws Exception;

    void putConfig(String key, String value) throws Exception;
}
