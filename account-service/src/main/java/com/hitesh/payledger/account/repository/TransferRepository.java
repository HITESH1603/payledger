package com.hitesh.payledger.account.repository;

import com.hitesh.payledger.account.entity.Transfer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {

    Optional<Transfer> findBySenderUserIdAndIdempotencyKey(
            UUID senderUserId,
            String idempotencyKey
    );
}

