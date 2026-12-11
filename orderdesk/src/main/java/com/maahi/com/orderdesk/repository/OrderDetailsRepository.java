package com.maahi.com.orderdesk.repository;

import com.maahi.com.orderdesk.entiy.OrderDetailsEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface OrderDetailsRepository extends JpaRepository<OrderDetailsEntity, String> {

    List<OrderDetailsEntity> findByCustomerName(String customerName);
}
