package com.movie.userservice.repository;

import com.movie.userservice.entity.PaymentTransaction;
import com.movie.userservice.enums.PaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;

@Repository
public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, UUID>, JpaSpecificationExecutor<PaymentTransaction> {

    Optional<PaymentTransaction> findByOrderCode(String orderCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PaymentTransaction t where t.orderCode = :orderCode")
    Optional<PaymentTransaction> findByOrderCodeForUpdate(@Param("orderCode") String orderCode);

    org.springframework.data.domain.Page<PaymentTransaction> findAllByUserIdOrderByCreatedAtDesc(
            UUID userId, org.springframework.data.domain.Pageable pageable);

    boolean existsByOrderCode(String orderCode);

    long countByStatus(PaymentStatus status);

    @Query("select coalesce(sum(t.amount), 0) from PaymentTransaction t where t.status = :status")
    BigDecimal sumAmountByStatus(@Param("status") PaymentStatus status);

    @Query("""
            select count(t) from PaymentTransaction t
            where t.status = :status and t.paidAt >= :from and t.paidAt < :to
            """)
    long countByStatusAndPaidAtBetween(
            @Param("status") PaymentStatus status,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    @Query("""
            select coalesce(sum(t.amount), 0) from PaymentTransaction t
            where t.status = :status and t.paidAt >= :from and t.paidAt < :to
            """)
    BigDecimal sumAmountByStatusAndPaidAtBetween(
            @Param("status") PaymentStatus status,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    @Query("""
            select function('date', t.paidAt), coalesce(sum(t.amount), 0), count(t)
            from PaymentTransaction t
            where t.status = :status and t.paidAt >= :from
            group by function('date', t.paidAt)
            order by function('date', t.paidAt)
            """)
    java.util.List<Object[]> aggregateDailyRevenue(
            @Param("status") PaymentStatus status,
            @Param("from") LocalDateTime from);

    @Query("""
            select t.planId, coalesce(sum(t.amount), 0), count(t)
            from PaymentTransaction t
            where t.status = :status
            group by t.planId
            order by coalesce(sum(t.amount), 0) desc
            """)
    java.util.List<Object[]> aggregateRevenueByPlan(@Param("status") PaymentStatus status);

    @Query("""
            select coalesce(t.paymentMethod, 'UNKNOWN'), coalesce(sum(t.amount), 0), count(t)
            from PaymentTransaction t
            where t.status = :status
            group by t.paymentMethod
            order by coalesce(sum(t.amount), 0) desc
            """)
    java.util.List<Object[]> aggregateRevenueByMethod(@Param("status") PaymentStatus status);
}
