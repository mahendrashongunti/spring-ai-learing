package com.maahi.com.orderdesk.ai.tool;

import com.maahi.com.orderdesk.entiy.OrderDetailsEntity;
import com.maahi.com.orderdesk.service.OrderDetailsService;
import lombok.AllArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Component
@AllArgsConstructor
public class OrderDetailsTools {

    private final OrderDetailsService orderDetailsService;

    @Tool(description = "Get the status, city, total price in INR and dates of one order by its id")
    public Optional<OrderInfo> getOrderDetails(
            @ToolParam(description = "Order id, for example ORD-1042") String orderId) {
        return orderDetailsService.getOrderDetailsById(orderId);
    }

    @Tool(description = "List all orders of one customer by the customer's full name")
    public List<OrderInfo> listOrders(
            @ToolParam(description = "Customer's full name, for example Priya Sharma") String customerName) {
        return orderDetailsService.getOrderDetailsByCustomerFullName(customerName);
    }

    @Tool(description = """
        Start the cancellation of an order. It does not cancel the order:
        it returns the text the customer must confirm on the order page.
        """)
    public String requestCancellation(@ToolParam(description = "Order id, for example ORD-1042") String orderId) {
        Optional<OrderInfo> orderInfo = orderDetailsService.getOrderDetailsById(orderId);
        return orderInfo
                .map(OrderDetailsTools::getCancellationMessageBasedOnStatus)
                .orElse("Order with " + orderId + " not found ");
    }

    private static @NonNull String getCancellationMessageBasedOnStatus(OrderInfo order) {
        return !order.status().equals("PLACED")
                ? "Order " + order.orderId() + " is " + order.status() + " and can't be cancelled."
                : "To cancel " + order.orderId() + " (INR " + order.totalInr()
                        + "), the customer must click Confirm cancellation on the order page.";
    }

    public record OrderInfo(
            String orderId,
            String customerName,
            String city,
            String status,
            double totalInr,
            LocalDate placedOn,
            LocalDate deliveredOn) {
        public static OrderInfo of(OrderDetailsEntity orderDetailsEntity) {
            return new OrderInfo(
                    orderDetailsEntity.getOrderId(),
                    orderDetailsEntity.getCustomerName(),
                    orderDetailsEntity.getCity(),
                    orderDetailsEntity.getStatus(),
                    orderDetailsEntity.getTotalInr().doubleValue(),
                    orderDetailsEntity.getPlacedOn(),
                    orderDetailsEntity.getDeliveredOn());
        }
    }
}
