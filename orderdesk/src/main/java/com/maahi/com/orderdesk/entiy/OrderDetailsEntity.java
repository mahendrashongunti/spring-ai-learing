package com.maahi.com.orderdesk.entiy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.proxy.HibernateProxy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/*
DROP TABLE IF EXISTS orders;
CREATE TABLE orders (
    order_id      VARCHAR(10) PRIMARY KEY,
    customer_name VARCHAR(50) NOT NULL,
    city          VARCHAR(30) NOT NULL,
    status        VARCHAR(20) NOT NULL,
    total_inr     DECIMAL(10, 2) NOT NULL,
    placed_on     DATE NOT NULL,
    delivered_on  DATE
);
**/

@Entity
@Getter
@Setter
@ToString
@NoArgsConstructor
@Table(name = "orders")
public class OrderDetailsEntity {
    @Id
    private String orderId;

    @Column
    private String customerName;

    @Column
    private String city;

    @Column
    private String status;

    @Column
    private BigDecimal totalInr;

    @Column
    private LocalDate placedOn;

    @Column
    private LocalDate deliveredOn;

    @Override
    public final boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null) return false;
        Class<?> oEffectiveClass = obj instanceof HibernateProxy
                ? ((HibernateProxy) obj).getHibernateLazyInitializer().getPersistentClass()
                : obj.getClass();
        Class<?> thisEffectiveClass = this instanceof HibernateProxy
                ? ((HibernateProxy) this).getHibernateLazyInitializer().getPersistentClass()
                : this.getClass();
        if (thisEffectiveClass != oEffectiveClass) return false;
        OrderDetailsEntity that = (OrderDetailsEntity) obj;
        return getOrderId() != null && Objects.equals(getOrderId(), that.getOrderId());
    }

    @Override
    public final int hashCode() {
        return this instanceof HibernateProxy
                ? ((HibernateProxy) this)
                        .getHibernateLazyInitializer()
                        .getPersistentClass()
                        .hashCode()
                : getClass().hashCode();
    }
}
