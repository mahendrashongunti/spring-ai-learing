package com.maahi.com.orderdesk.service;

import com.maahi.com.orderdesk.ai.tool.OrderDetailsTools;
import com.maahi.com.orderdesk.entiy.OrderDetailsEntity;
import com.maahi.com.orderdesk.repository.OrderDetailsRepository;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Service
@AllArgsConstructor
@Slf4j
public class OrderDetailsService {
    private final OrderDetailsRepository orderDetailsRepository;

    public Optional<OrderDetailsTools.OrderInfo> getOrderDetailsById(@NotBlank String orderId) {
        return orderDetailsRepository.findById(orderId).map(OrderDetailsTools.OrderInfo::of);
    }

    public List<OrderDetailsTools.OrderInfo> getOrderDetailsByCustomerFullName(String customerName) {
        List<OrderDetailsEntity> orderDetailsEntityList = orderDetailsRepository.findByCustomerName(customerName);
        return orderDetailsEntityList.isEmpty()
                ? Collections.emptyList()
                : orderDetailsEntityList.stream()
                        .map(OrderDetailsTools.OrderInfo::of)
                        .toList();
    }
}
