package com.example.bankapp.controller;

import com.example.bankapp.dto.InsightsSummary;
import com.example.bankapp.service.AccountService;
import com.example.bankapp.service.InsightsService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/insights")
public class InsightsApiController {

    private final AccountService accountService;
    private final InsightsService insightsService;

    public InsightsApiController(AccountService accountService, InsightsService insightsService) {
        this.accountService = accountService;
        this.insightsService = insightsService;
    }

    @GetMapping("/summary")
    public InsightsSummary summary(Authentication authentication) {
        return insightsService.summaryFor(accountService.findAccountByUsername(authentication.getName()));
    }
}
