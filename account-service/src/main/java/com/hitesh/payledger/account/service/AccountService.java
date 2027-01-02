
package com.hitesh.payledger.account.service;

import com.hitesh.payledger.account.dto.AccountResponse;
import com.hitesh.payledger.account.dto.CreateAccountRequest;
import com.hitesh.payledger.account.dto.DepositRequest;
import com.hitesh.payledger.account.dto.DepositResponse;
import com.hitesh.payledger.account.dto.TransferRequest;
import com.hitesh.payledger.account.dto.TransferResponse;
import com.hitesh.payledger.account.entity.Account;
import com.hitesh.payledger.account.entity.AccountStatus;
import com.hitesh.payledger.account.entity.LedgerEntry;
import com.hitesh.payledger.account.entity.LedgerEntryType;
import com.hitesh.payledger.account.entity.LedgerTransaction;
import com.hitesh.payledger.account.entity.LedgerTransactionType;
import com.hitesh.payledger.account.entity.Transfer;
import com.hitesh.payledger.account.repository.AccountRepository;
import com.hitesh.payledger.account.repository.LedgerEntryRepository;
import com.hitesh.payledger.account.repository.LedgerTransactionRepository;
import com.hitesh.payledger.account.repository.TransferRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AccountService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final AccountRepository accountRepository;
    private final LedgerTransactionRepository ledgerTransactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final TransferRepository transferRepository;

    public AccountService(
            AccountRepository accountRepository,
            LedgerTransactionRepository ledgerTransactionRepository,
            LedgerEntryRepository ledgerEntryRepository,
            TransferRepository transferRepository
    ) {
        this.accountRepository = accountRepository;
        this.ledgerTransactionRepository = ledgerTransactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.transferRepository = transferRepository;
    }

    @Transactional
    public AccountResponse createAccount(UUID userId, CreateAccountRequest request) {
        String accountNumber = generateAccountNumber();

        Account account = new Account(userId, accountNumber);

        return AccountResponse.from(accountRepository.save(account));
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> getAccounts(UUID userId) {
        return accountRepository.findAllByUserId(userId)
                .stream()
                .map(AccountResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccount(UUID accountId, UUID userId) {
        Account account = accountRepository.findByIdAndUserId(accountId, userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Account not found"
                ));

        return AccountResponse.from(account);
    }

    @Transactional
    public DepositResponse deposit(
            UUID accountId,
            UUID userId,
            DepositRequest request
    ) {
        Account account = accountRepository
                .findByIdAndUserIdForUpdate(accountId, userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Account not found"
                ));

        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Account is not active"
            );
        }

        account.credit(request.amount());

        LedgerTransaction transaction = ledgerTransactionRepository.save(
                new LedgerTransaction(LedgerTransactionType.DEPOSIT, null)
        );

        LedgerEntry customerEntry = new LedgerEntry(
                transaction.getId(),
                account.getId(),
                null,
                LedgerEntryType.CREDIT,
                request.amount(),
                "Account deposit"
        );

        LedgerEntry clearingEntry = new LedgerEntry(
                transaction.getId(),
                null,
                "DEPOSIT_CLEARING",
                LedgerEntryType.DEBIT,
                request.amount(),
                "Deposit clearing"
        );

        ledgerEntryRepository.saveAll(List.of(customerEntry, clearingEntry));

        return new DepositResponse(
                transaction.getId(),
                account.getId(),
                request.amount(),
                account.getBalance(),
                account.getCurrency(),
                transaction.getCreatedAt()
        );
    }

    @Transactional
    public TransferResponse transfer(
            UUID userId,
            TransferRequest request,
            String idempotencyKey
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()
                || idempotencyKey.length() > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A valid Idempotency-Key header is required"
            );
        }

        UUID sourceId = request.sourceAccountId();
        UUID destinationId = request.destinationAccountId();
        BigDecimal amount = request.amount();

        if (sourceId.equals(destinationId)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Source and destination accounts must be different"
            );
        }

        Transfer existing = findExistingTransfer(userId, idempotencyKey);

        if (existing != null) {
            return getExistingTransferResponse(existing, request);
        }

        List<UUID> accountIds = List.of(sourceId, destinationId)
                .stream()
                .sorted(Comparator.naturalOrder())
                .toList();

        Map<UUID, Account> lockedAccounts = new HashMap<>();

        for (UUID accountId : accountIds) {
            Account account = accountRepository.findByIdForUpdate(accountId)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND, "Account not found"
                    ));

            lockedAccounts.put(accountId, account);
        }

        // Check again after locking to handle concurrent retries.
        existing = findExistingTransfer(userId, idempotencyKey);

        if (existing != null) {
            return getExistingTransferResponse(existing, request);
        }

        Account source = lockedAccounts.get(sourceId);
        Account destination = lockedAccounts.get(destinationId);

        if (!source.getUserId().equals(userId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Account not found"
            );
        }

        if (source.getStatus() != AccountStatus.ACTIVE
                || destination.getStatus() != AccountStatus.ACTIVE) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Both accounts must be active"
            );
        }

        if (!source.getCurrency().equals(destination.getCurrency())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Account currencies do not match"
            );
        }

        if (source.getBalance().compareTo(amount) < 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Insufficient funds"
            );
        }

        source.debit(amount);
        destination.credit(amount);

        LedgerTransaction transaction = ledgerTransactionRepository.save(
                new LedgerTransaction(LedgerTransactionType.TRANSFER, null)
        );

        LedgerEntry debitEntry = new LedgerEntry(
                transaction.getId(),
                source.getId(),
                null,
                LedgerEntryType.DEBIT,
                amount,
                "Money transfer"
        );

        LedgerEntry creditEntry = new LedgerEntry(
                transaction.getId(),
                destination.getId(),
                null,
                LedgerEntryType.CREDIT,
                amount,
                "Money transfer"
        );

        ledgerEntryRepository.saveAll(List.of(debitEntry, creditEntry));

        Transfer transfer = transferRepository.save(
                new Transfer(
                        transaction.getId(),
                        userId,
                        sourceId,
                        destinationId,
                        amount,
                        idempotencyKey
                )
        );

        return TransferResponse.from(transfer);
    }

    private Transfer findExistingTransfer(UUID userId, String idempotencyKey) {
        return transferRepository
                .findBySenderUserIdAndIdempotencyKey(userId, idempotencyKey)
                .orElse(null);
    }

    private TransferResponse getExistingTransferResponse(
            Transfer existing,
            TransferRequest request
    ) {
        boolean sameRequest =
                existing.getSourceAccountId().equals(request.sourceAccountId())
                        && existing.getDestinationAccountId().equals(request.destinationAccountId())
                        && existing.getAmount().compareTo(request.amount()) == 0;

        if (!sameRequest) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Idempotency key was already used for a different transfer"
            );
        }

        return TransferResponse.from(existing);
    }

    private String generateAccountNumber() {
        for (int attempt = 0; attempt < 5; attempt++) {
            String accountNumber = String.format("%012d",
                    RANDOM.nextLong(1_000_000_000_000L));

            if (!accountRepository.existsByAccountNumber(accountNumber)) {
                return accountNumber;
            }
        }

        throw new IllegalStateException("Could not generate a unique account number");
    }
}
