
package com.hitesh.payledger.account.service;

import com.hitesh.payledger.account.dto.DepositRequest;
import com.hitesh.payledger.account.dto.DepositResponse;
import com.hitesh.payledger.account.entity.*;
import com.hitesh.payledger.account.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private LedgerTransactionRepository ledgerTransactionRepository;

    @Mock
    private LedgerEntryRepository ledgerEntryRepository;

    @InjectMocks
    private AccountService accountService;

    private UUID userId;
    private UUID accountId;
    private Account account;

    @BeforeEach
    void setUp() throws Exception {
        userId = UUID.randomUUID();
        accountId = UUID.randomUUID();
        account = new Account(userId, "123456789012");

        setField(account, "id", accountId);
    }

    @Test
    void depositShouldCreditAccountAndCreateBalancedLedgerEntries() {
        when(accountRepository.findByIdAndUserIdForUpdate(accountId, userId))
                .thenReturn(Optional.of(account));

        when(ledgerTransactionRepository.save(any(LedgerTransaction.class)))
                .thenAnswer(invocation -> {
                    LedgerTransaction transaction = invocation.getArgument(0);
                    setField(transaction, "id", UUID.randomUUID());
                    setField(transaction, "createdAt", Instant.now());
                    return transaction;
                });

        DepositResponse response = accountService.deposit(
                accountId,
                userId,
                new DepositRequest(new BigDecimal("500.00"))
        );

        assertEquals(new BigDecimal("500.00"), account.getBalance());
        assertEquals(new BigDecimal("500.00"), response.balance());
        assertEquals(accountId, response.accountId());
        assertEquals(new BigDecimal("500.00"), response.amount());
        assertNotNull(response.transactionId());
        assertNotNull(response.createdAt());

        ArgumentCaptor<List<LedgerEntry>> captor = ArgumentCaptor.captor();

        verify(ledgerEntryRepository).saveAll(captor.capture());

        List<LedgerEntry> entries = captor.getValue();

        assertEquals(2, entries.size());

        LedgerEntry customerEntry = entries.stream()
                .filter(entry -> entry.getAccountId() != null)
                .findFirst()
                .orElseThrow();

        LedgerEntry clearingEntry = entries.stream()
                .filter(entry -> entry.getSystemAccount() != null)
                .findFirst()
                .orElseThrow();

        assertEquals(LedgerEntryType.CREDIT, customerEntry.getEntryType());
        assertEquals(LedgerEntryType.DEBIT, clearingEntry.getEntryType());

        assertEquals(new BigDecimal("500.00"), customerEntry.getAmount());
        assertEquals(new BigDecimal("500.00"), clearingEntry.getAmount());

        assertEquals("DEPOSIT_CLEARING", clearingEntry.getSystemAccount());

        assertEquals(response.transactionId(), customerEntry.getTransactionId());
        assertEquals(response.transactionId(), clearingEntry.getTransactionId());

        verify(accountRepository).findByIdAndUserIdForUpdate(accountId, userId);
        verify(ledgerTransactionRepository).save(any(LedgerTransaction.class));
    }

    @Test
    void depositShouldRejectInactiveAccount() throws Exception {
        setField(account, "status", AccountStatus.FROZEN);

        when(accountRepository.findByIdAndUserIdForUpdate(accountId, userId))
                .thenReturn(Optional.of(account));

        assertThrows(ResponseStatusException.class, () ->
                accountService.deposit(
                        accountId,
                        userId,
                        new DepositRequest(new BigDecimal("500.00"))
                )
        );

        assertEquals(BigDecimal.ZERO, account.getBalance());

        verifyNoInteractions(ledgerTransactionRepository, ledgerEntryRepository);
    }

    @Test
    void depositShouldRejectAccountNotOwnedByUser() {
        when(accountRepository.findByIdAndUserIdForUpdate(accountId, userId))
                .thenReturn(Optional.empty());

        assertThrows(ResponseStatusException.class, () ->
                accountService.deposit(
                        accountId,
                        userId,
                        new DepositRequest(new BigDecimal("500.00"))
                )
        );

        verifyNoInteractions(ledgerTransactionRepository, ledgerEntryRepository);
    }

    private void setField(Object target, String fieldName, Object value)
            throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
