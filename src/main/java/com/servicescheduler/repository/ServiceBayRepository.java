package com.servicescheduler.repository;

import com.servicescheduler.domain.ServiceBay;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ServiceBayRepository extends JpaRepository<ServiceBay, Long> {

    List<ServiceBay> findByDealershipIdAndActiveTrueOrderByIdAsc(Long dealershipId);
}
