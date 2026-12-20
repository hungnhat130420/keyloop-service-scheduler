package com.servicescheduler.repository;

import com.servicescheduler.domain.Dealership;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface DealershipRepository extends JpaRepository<Dealership, Long> {

    /**
     * Takes a row lock (SELECT ... FOR UPDATE) on the dealership. Bookings for the same dealership
     * are serialised through this lock, so two requests can never both see the same technician or
     * bay as free and double-book it. Bookings for different dealerships still run in parallel.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Dealership d where d.id = :id")
    Optional<Dealership> findByIdForUpdate(@Param("id") Long id);
}
