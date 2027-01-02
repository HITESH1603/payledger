package com.hitesh.payledger.account.controller;

import com.hitesh.payledger.account.dto.AccountResponse;
import com.hitesh.payledger.account.dto.CreateAccountRequest;
import com.hitesh.payledger.account.dto.DepositRequest;
import com.hitesh.payledger.account.dto.DepositResponse;
import com.hitesh.payledger.account.service.AccountService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse createAccount(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateAccountRequest request
    ) {
        return accountService.createAccount(getUserId(jwt), request);
    }

    @GetMapping
    public List<AccountResponse> getAccounts(
            @AuthenticationPrincipal Jwt jwt
    ) {
        return accountService.getAccounts(getUserId(jwt));
    }

    @GetMapping("/{accountId}")
    public AccountResponse getAccount(
            @PathVariable UUID accountId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return accountService.getAccount(accountId, getUserId(jwt));
    }

    @PostMapping("/{accountId}/deposits")
    @ResponseStatus(HttpStatus.CREATED)
    public DepositResponse deposit(
            @PathVariable UUID accountId,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody DepositRequest request
    ) {
        return accountService.deposit(accountId, getUserId(jwt), request);
    }

    private UUID getUserId(Jwt jwt) {
        String subject = jwt.getSubject();

        if (subject == null || subject.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid authentication token"
            );
        }

        try {
            return UUID.fromString(subject);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid authentication token"
            );
        }
    }
}
