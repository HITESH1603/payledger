package com.hitesh.payledger.account.service;

import com.hitesh.payledger.account.dto.AccountResponse;
import com.hitesh.payledger.account.dto.CreateAccountRequest;
import com.hitesh.payledger.account.dto.DepositRequest;
import com.hitesh.payledger.account.dto.DepositResponse;
import com.hitesh.payledger.account.entity.Account;
import com.hitesh.payledger.account.entity.AccountStatus;
import com.hitesh.payledger.account.entity.LedgerEntry;
import com.hitesh.payledger.account.entity.LedgerEntryType;
import com.hitesh.payledger.account.entity.LedgerTransaction;
import com.hitesh.payledger.account.entity.LedgerTransactionType;
import com.hitesh.payledger.account.repository.AccountRepository;
import com.hitesh.payledger.account.repository.LedgerEntryRepository;
import com.hitesh.payledger.account.repository.LedgerTransactionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.util.List;
import java.util.UUID;

@Service
public class AccountService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final AccountRepository accountRepository;
    private final LedgerTransactionRepository ledgerTransactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public AccountService(
            AccountRepository accountRepository,
            LedgerTransactionRepository ledgerTransactionRepository,
            LedgerEntryRepository ledgerEntryRepository
    ) {
        this.accountRepository = accountRepository;
        this.ledgerTransactionRepository = ledgerTransactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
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
