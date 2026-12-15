package com.example.bankapp.controller;

import com.example.bankapp.MongoIntegrationTest;
import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.model.TransactionCategory;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class InsightsApiControllerTest extends MongoIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @BeforeEach
    void setUp() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        Account alice = accountRepository.save(new Account("alice", "x", new BigDecimal("500.00"), null));
        Account bob = accountRepository.save(new Account("bob", "x", new BigDecimal("100.00"), null));
        LocalDateTime now = LocalDateTime.now();
        transactionRepository.save(new Transaction(new BigDecimal("1000.00"), "Deposit", now, alice.getId(), TransactionCategory.DEPOSIT, null));
        transactionRepository.save(new Transaction(new BigDecimal("200.00"), "Transfer Out to bob", now, alice.getId(), TransactionCategory.TRANSFER_OUT, "bob"));
        transactionRepository.save(new Transaction(new BigDecimal("200.00"), "Transfer In from alice", now, bob.getId(), TransactionCategory.TRANSFER_IN, "alice"));
    }

    @Test
    void returnsTheSignedInUsersSummary() throws Exception {
        mockMvc.perform(get("/api/insights/summary").with(user("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.dataStore").value("MongoDB"))
                .andExpect(jsonPath("$.totals.deposits").value(1000.00))
                .andExpect(jsonPath("$.totals.transfersIn").value(0.00))
                .andExpect(jsonPath("$.totals.transfersOut").value(200.00))
                .andExpect(jsonPath("$.monthly.length()").value(6))
                .andExpect(jsonPath("$.monthly[5].moneyIn").value(1000.00))
                .andExpect(jsonPath("$.monthly[5].moneyOut").value(200.00))
                .andExpect(jsonPath("$.topCounterparties[0].username").value("bob"))
                .andExpect(jsonPath("$.topCounterparties[0].direction").value("OUT"))
                .andExpect(jsonPath("$.topCounterparties[0].count").value(1))
                // two-decimal JSON numbers, not strings
                .andExpect(content().string(containsString("\"balance\":500.00")))
                .andExpect(content().string(containsString("\"transfersIn\":0.00")));
    }

    @Test
    void returnsOnlyTheCallersData() throws Exception {
        mockMvc.perform(get("/api/insights/summary").with(user("bob")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("bob"))
                .andExpect(jsonPath("$.totals.deposits").value(0.00))
                .andExpect(jsonPath("$.totals.transfersIn").value(200.00))
                .andExpect(jsonPath("$.topCounterparties[0].username").value("alice"))
                .andExpect(jsonPath("$.topCounterparties[0].direction").value("IN"));
    }

    @Test
    void requiresASignedInUser() throws Exception {
        mockMvc.perform(get("/api/insights/summary"))
                .andExpect(status().isUnauthorized());
    }
}
