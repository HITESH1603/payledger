package com.hitesh.payledger.account.dto;

import jakarta.validation.constraints.Pattern;

public record CreateAccountRequest(
        @Pattern(regexp = "INR", message = "Only INR accounts are supported")
        String currency
) {
}