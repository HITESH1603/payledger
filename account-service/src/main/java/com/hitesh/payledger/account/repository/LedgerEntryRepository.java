package com.hitesh.payledger.account.repository;

import com.hitesh.payledger.account.entity.LedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface LedgerEntryRepository
        extends JpaRepository<LedgerEntry, UUID> {

    List<LedgerEntry> findAllByTransactionId(UUID transactionId);

    List<LedgerEntry> findAllByAccountIdOrderByCreatedAtDesc(UUID accountId);
}
