
package com.hitesh.payledger.account.service;

import com.hitesh.payledger.account.dto.DepositRequest;
import com.hitesh.payledger.account.dto.DepositResponse;
import com.hitesh.payledger.account.dto.TransferRequest;
import com.hitesh.payledger.account.dto.TransferResponse;
import com.hitesh.payledger.account.entity.*;
import com.hitesh.payledger.account.repository.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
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

    @Mock
    private TransferRepository transferRepository;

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

    @Test
    void transferShouldDebitSourceCreditDestinationAndCreateLedgerEntries()
            throws Exception {
        UUID destinationId = UUID.randomUUID();
        Account destination = createAccount(UUID.randomUUID(), destinationId, "200.00");

        setField(account, "balance", new BigDecimal("1000.00"));

        stubLockedAccounts(destinationId, destination);
        stubTransferPersistence();

        TransferResponse response = accountService.transfer(
                userId,
                new TransferRequest(
                        accountId,
                        destinationId,
                        new BigDecimal("300.00")
                ),
                "transfer-001"
        );

        assertEquals(new BigDecimal("700.00"), account.getBalance());
        assertEquals(new BigDecimal("500.00"), destination.getBalance());
        assertNotNull(response);

        ArgumentCaptor<List<LedgerEntry>> captor = ArgumentCaptor.captor();
        verify(ledgerEntryRepository).saveAll(captor.capture());

        List<LedgerEntry> entries = captor.getValue();

        assertEquals(2, entries.size());

        LedgerEntry debit = entries.stream()
                .filter(entry -> entry.getEntryType() == LedgerEntryType.DEBIT)
                .findFirst()
                .orElseThrow();

        LedgerEntry credit = entries.stream()
                .filter(entry -> entry.getEntryType() == LedgerEntryType.CREDIT)
                .findFirst()
                .orElseThrow();

        assertEquals(accountId, debit.getAccountId());
        assertEquals(destinationId, credit.getAccountId());
        assertEquals(new BigDecimal("300.00"), debit.getAmount());
        assertEquals(new BigDecimal("300.00"), credit.getAmount());
        assertEquals(debit.getTransactionId(), credit.getTransactionId());

        verify(transferRepository).save(any(Transfer.class));
    }

    @Test
    void transferShouldRejectInsufficientFunds() throws Exception {
        UUID destinationId = UUID.randomUUID();
        Account destination = createAccount(UUID.randomUUID(), destinationId, "100.00");

        setField(account, "balance", new BigDecimal("200.00"));

        stubLockedAccounts(destinationId, destination);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> accountService.transfer(
                        userId,
                        new TransferRequest(
                                accountId,
                                destinationId,
                                new BigDecimal("300.00")
                        ),
                        "transfer-002"
                )
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals(new BigDecimal("200.00"), account.getBalance());
        assertEquals(new BigDecimal("100.00"), destination.getBalance());

        verifyNoInteractions(
                ledgerTransactionRepository,
                ledgerEntryRepository
        );
        verify(transferRepository, never()).save(any(Transfer.class));
    }

    @Test
    void transferShouldRejectSourceAccountNotOwnedByUser() throws Exception {
        UUID destinationId = UUID.randomUUID();
        UUID anotherUserId = UUID.randomUUID();

        Account foreignSource = createAccount(
                anotherUserId, accountId, "500.00"
        );
        Account destination = createAccount(
                UUID.randomUUID(), destinationId, "100.00"
        );

        when(accountRepository.findByIdForUpdate(accountId))
                .thenReturn(Optional.of(foreignSource));
        when(accountRepository.findByIdForUpdate(destinationId))
                .thenReturn(Optional.of(destination));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> accountService.transfer(
                        userId,
                        new TransferRequest(
                                accountId,
                                destinationId,
                                new BigDecimal("100.00")
                        ),
                        "transfer-003"
                )
        );

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        assertEquals(new BigDecimal("500.00"), foreignSource.getBalance());
        assertEquals(new BigDecimal("100.00"), destination.getBalance());

        verifyNoInteractions(
                ledgerTransactionRepository,
                ledgerEntryRepository
        );
        verify(transferRepository, never()).save(any(Transfer.class));
    }

    @Test
    void transferShouldRejectInactiveDestination() throws Exception {
        UUID destinationId = UUID.randomUUID();
        Account destination = createAccount(UUID.randomUUID(), destinationId, "100.00");

        setField(account, "balance", new BigDecimal("500.00"));
        setField(destination, "status", AccountStatus.FROZEN);

        stubLockedAccounts(destinationId, destination);

        assertThrows(ResponseStatusException.class, () ->
                accountService.transfer(
                        userId,
                        new TransferRequest(
                                accountId,
                                destinationId,
                                new BigDecimal("100.00")
                        ),
                        "transfer-004"
                )
        );

        assertEquals(new BigDecimal("500.00"), account.getBalance());
        assertEquals(new BigDecimal("100.00"), destination.getBalance());

        verifyNoInteractions(
                ledgerTransactionRepository,
                ledgerEntryRepository
        );
        verify(transferRepository, never()).save(any(Transfer.class));
    }

    @Test
    void transferShouldReturnExistingTransferForRepeatedIdempotencyKey()
            throws Exception {
        UUID destinationId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();

        Transfer existing = new Transfer(
                transactionId,
                userId,
                accountId,
                destinationId,
                new BigDecimal("100.00"),
                "transfer-005"
        );

        setField(existing, "id", UUID.randomUUID());
        setField(existing, "createdAt", Instant.now());

        when(transferRepository.findBySenderUserIdAndIdempotencyKey(
                userId, "transfer-005"
        )).thenReturn(Optional.of(existing));

        TransferResponse response = accountService.transfer(
                userId,
                new TransferRequest(
                        accountId,
                        destinationId,
                        new BigDecimal("100.00")
                ),
                "transfer-005"
        );

        assertNotNull(response);

        verifyNoInteractions(accountRepository);
        verifyNoInteractions(ledgerTransactionRepository, ledgerEntryRepository);
        verify(transferRepository, never()).save(any(Transfer.class));
    }

    @Test
    void transferShouldRejectIdempotencyKeyReusedWithDifferentRequest()
            throws Exception {
        UUID destinationId = UUID.randomUUID();

        Transfer existing = new Transfer(
                UUID.randomUUID(),
                userId,
                accountId,
                destinationId,
                new BigDecimal("100.00"),
                "transfer-006"
        );

        setField(existing, "id", UUID.randomUUID());
        setField(existing, "createdAt", Instant.now());

        when(transferRepository.findBySenderUserIdAndIdempotencyKey(
                userId, "transfer-006"
        )).thenReturn(Optional.of(existing));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> accountService.transfer(
                        userId,
                        new TransferRequest(
                                accountId,
                                destinationId,
                                new BigDecimal("200.00")
                        ),
                        "transfer-006"
                )
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        verifyNoInteractions(accountRepository);
        verifyNoInteractions(ledgerTransactionRepository, ledgerEntryRepository);
        verify(transferRepository, never()).save(any(Transfer.class));
    }

    private Account createAccount(UUID ownerId, UUID id, String balance)
            throws Exception {
        Account created = new Account(ownerId, UUID.randomUUID().toString());
        setField(created, "id", id);
        setField(created, "balance", new BigDecimal(balance));
        return created;
    }

    private void stubLockedAccounts(UUID destinationId, Account destination) {
        when(accountRepository.findByIdForUpdate(accountId))
                .thenReturn(Optional.of(account));
        when(accountRepository.findByIdForUpdate(destinationId))
                .thenReturn(Optional.of(destination));
    }

    private void stubTransferPersistence() throws Exception {
        when(ledgerTransactionRepository.save(any(LedgerTransaction.class)))
                .thenAnswer(invocation -> {
                    LedgerTransaction transaction = invocation.getArgument(0);
                    setField(transaction, "id", UUID.randomUUID());
                    setField(transaction, "createdAt", Instant.now());
                    return transaction;
                });

        when(transferRepository.save(any(Transfer.class)))
                .thenAnswer(invocation -> {
                    Transfer transfer = invocation.getArgument(0);
                    setField(transfer, "id", UUID.randomUUID());
                    setField(transfer, "createdAt", Instant.now());
                    return transfer;
                });
    }

    private void setField(Object target, String fieldName, Object value)
            throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
