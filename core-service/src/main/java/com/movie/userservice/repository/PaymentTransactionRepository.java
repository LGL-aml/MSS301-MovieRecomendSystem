package com.movie.userservice.repository;

import com.movie.userservice.entity.PaymentTransaction;
import com.movie.userservice.enums.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, UUID> {

    Optional<PaymentTransaction> findByOrderCode(String orderCode);

    Page<PaymentTransaction> findAllByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    boolean existsByOrderCode(String orderCode);

    long countByStatus(PaymentStatus status);

    @Query("select coalesce(sum(t.amount), 0) from PaymentTransaction t where t.status = :status")
    BigDecimal sumAmountByStatus(@Param("status") PaymentStatus status);
}
