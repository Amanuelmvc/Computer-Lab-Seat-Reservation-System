package com.group9.labseat.repo;

import java.util.List;

/** Storage seam for labs and their seats. */
public interface LabRepository {

    List<LabRecord> findAllLabs() throws Exception;

    /** Inserts or updates the lab and makes sure seat rows 1..seatCount exist. */
    void upsert(LabRecord lab) throws Exception;

    void deleteLab(String labId) throws Exception;

    void updateSeat(String labId, int seatNumber, String status) throws Exception;
}
