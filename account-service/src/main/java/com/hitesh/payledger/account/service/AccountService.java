package com.hitesh.payledger.account.service;

import com.hitesh.payledger.account.dto.AccountResponse;
import com.hitesh.payledger.account.dto.CreateAccountRequest;
import com.hitesh.payledger.account.entity.Account;
import com.hitesh.payledger.account.repository.AccountRepository;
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

    public AccountService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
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