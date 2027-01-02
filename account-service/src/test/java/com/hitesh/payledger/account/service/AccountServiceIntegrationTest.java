
package com.hitesh.payledger.account.service;

import com.hitesh.payledger.account.dto.TransferRequest;
import com.hitesh.payledger.account.entity.Account;
import com.hitesh.payledger.account.entity.LedgerEntry;
import com.hitesh.payledger.account.entity.LedgerEntryType;
import com.hitesh.payledger.account.repository.AccountRepository;
import com.hitesh.payledger.account.repository.LedgerEntryRepository;
import com.hitesh.payledger.account.repository.TransferRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@Import(AccountService.class)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AccountServiceIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17-alpine")
                    .withDatabaseName("payledger_test")
                    .withUsername("test")
                    .withPassword("test");

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Test
    void transferShouldPersistBothBalancesAndLedgerEntries() {
        UUID userId = UUID.randomUUID();

        Account source = createFundedAccount(userId, "5000.00");
        Account destination = createFundedAccount(
                UUID.randomUUID(), "2000.00"
        );

        var response = accountService.transfer(
                userId,
                new TransferRequest(
                        source.getId(),
                        destination.getId(),
                        new BigDecimal("1000.00")
                ),
                "integration-success-1"
        );

        Account updatedSource = accountRepository.findById(source.getId())
                .orElseThrow();

        Account updatedDestination = accountRepository
                .findById(destination.getId())
                .orElseThrow();

        assertEquals(
                0,
                updatedSource.getBalance().compareTo(new BigDecimal("4000.00"))
        );

        assertEquals(
                0,
                updatedDestination.getBalance().compareTo(new BigDecimal("3000.00"))
        );

        List<LedgerEntry> entries =
                ledgerEntryRepository.findAllByTransactionId(
                        response.ledgerTransactionId()
                );

        assertEquals(2, entries.size());

        assertTrue(entries.stream().anyMatch(
                entry -> entry.getEntryType() == LedgerEntryType.DEBIT
        ));

        assertTrue(entries.stream().anyMatch(
                entry -> entry.getEntryType() == LedgerEntryType.CREDIT
        ));
    }

    @Test
    void concurrentTransfersShouldNotOverspendSourceAccount() throws Exception {
        UUID userId = UUID.randomUUID();

        Account source = createFundedAccount(userId, "5000.00");
        Account destinationOne = createFundedAccount(
                UUID.randomUUID(), "0.00"
        );
        Account destinationTwo = createFundedAccount(
                UUID.randomUUID(), "0.00"
        );

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Boolean> first = executor.submit(() -> attemptTransfer(
                    userId,
                    source.getId(),
                    destinationOne.getId(),
                    "concurrent-transfer-1",
                    ready,
                    start
            ));

            Future<Boolean> second = executor.submit(() -> attemptTransfer(
                    userId,
                    source.getId(),
                    destinationTwo.getId(),
                    "concurrent-transfer-2",
                    ready,
                    start
            ));

            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();

            boolean firstSucceeded = first.get(30, TimeUnit.SECONDS);
            boolean secondSucceeded = second.get(30, TimeUnit.SECONDS);

            assertNotEquals(
                    firstSucceeded,
                    secondSucceeded,
                    "Exactly one concurrent transfer should succeed"
            );
        }

        Account updatedSource = accountRepository.findById(source.getId())
                .orElseThrow();

        Account updatedDestinationOne = accountRepository
                .findById(destinationOne.getId())
                .orElseThrow();

        Account updatedDestinationTwo = accountRepository
                .findById(destinationTwo.getId())
                .orElseThrow();

        assertEquals(
                0,
                updatedSource.getBalance().compareTo(new BigDecimal("1000.00"))
        );

        BigDecimal totalReceived = updatedDestinationOne.getBalance()
                .add(updatedDestinationTwo.getBalance());

        assertEquals(
                0,
                totalReceived.compareTo(new BigDecimal("4000.00"))
        );

        assertEquals(1, transferRepository.count());
        assertEquals(2, ledgerEntryRepository.count());
    }

    private boolean attemptTransfer(
            UUID userId,
            UUID sourceId,
            UUID destinationId,
            String idempotencyKey,
            CountDownLatch ready,
            CountDownLatch start
    ) throws InterruptedException {

        ready.countDown();

        if (!start.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Concurrent test did not start");
        }

        try {
            accountService.transfer(
                    userId,
                    new TransferRequest(
                            sourceId,
                            destinationId,
                            new BigDecimal("4000.00")
                    ),
                    idempotencyKey
            );

            return true;
        } catch (ResponseStatusException exception) {
            if (exception.getStatusCode() == HttpStatus.CONFLICT) {
                return false;
            }

            throw exception;
        }
    }

    private Account createFundedAccount(UUID userId, String balance) {
        Account account = new Account(
                userId,
                UUID.randomUUID().toString().replace("-", "").substring(0, 12)
        );

        BigDecimal amount = new BigDecimal(balance);

        if (amount.signum() > 0) {
            account.credit(amount);
        }

        return accountRepository.saveAndFlush(account);
    }
}
