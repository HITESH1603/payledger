package com.hitesh.payledger.account.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record DepositResponse(
        UUID transactionId,
        UUID accountId,
        BigDecimal amount,
        BigDecimal balance,
        String currency,
        Instant createdAt
) {
}
