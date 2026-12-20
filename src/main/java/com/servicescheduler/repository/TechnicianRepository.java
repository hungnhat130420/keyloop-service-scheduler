package com.servicescheduler.repository;

import com.servicescheduler.domain.Technician;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TechnicianRepository extends JpaRepository<Technician, Long> {

    /** Active technicians at the dealership who are qualified for the service type, in a stable order. */
    @Query(value = """
            SELECT t.* FROM technician t
            JOIN technician_skill s ON s.technician_id = t.id
            WHERE t.dealership_id = :dealershipId
              AND s.service_type_id = :serviceTypeId
              AND t.active = TRUE
            ORDER BY t.id
            """, nativeQuery = true)
    List<Technician> findQualified(@Param("dealershipId") Long dealershipId,
                                   @Param("serviceTypeId") Long serviceTypeId);
}
