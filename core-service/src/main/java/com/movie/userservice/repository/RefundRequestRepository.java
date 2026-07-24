package com.movie.userservice.repository;

import com.movie.userservice.entity.RefundRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface RefundRequestRepository
        extends JpaRepository<RefundRequest, UUID>, JpaSpecificationExecutor<RefundRequest> {

    boolean existsByPaymentTransactionId(UUID paymentTransactionId);

    List<RefundRequest> findAllByUserIdOrderByCreatedAtDesc(UUID userId);
}
