package com.example.bankapp.controller;

import com.example.bankapp.MongoContainerTestBase;
import com.example.bankapp.model.Account;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import com.example.bankapp.service.AccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class InsightsApiControllerTest extends MongoContainerTestBase {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @BeforeEach
    void setUp() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        Account alice = accountService.registerAccount("alice", "pw");
        accountService.registerAccount("bob", "pw");
        accountService.deposit(alice, new BigDecimal("1000"));
        accountService.withdraw(alice, new BigDecimal("300"));
        accountService.transferAmount(alice, "bob", new BigDecimal("200"));
    }

    @Test
    @WithMockUser(username = "alice")
    void returnsTheContractShapeForTheSignedInUser() throws Exception {
        mockMvc.perform(get("/api/insights/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.dataStore").value("MongoDB"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"balance\":500.00")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "\"totals\":{\"deposits\":1000.00,\"withdrawals\":300.00,\"transfersIn\":0.00,\"transfersOut\":200.00}")))
                .andExpect(jsonPath("$.monthly", hasSize(6)))
                .andExpect(jsonPath("$.monthly[5].moneyIn").value(1000.00))
                .andExpect(jsonPath("$.monthly[5].moneyOut").value(500.00))
                .andExpect(jsonPath("$.topCounterparties", hasSize(1)))
                .andExpect(jsonPath("$.topCounterparties[0].username").value("bob"))
                .andExpect(jsonPath("$.topCounterparties[0].direction").value("OUT"))
                .andExpect(jsonPath("$.topCounterparties[0].total").value(200.00))
                .andExpect(jsonPath("$.topCounterparties[0].count").value(1));
    }

    @Test
    @WithMockUser(username = "bob")
    void onlyReturnsTheCallersOwnData() throws Exception {
        mockMvc.perform(get("/api/insights/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("bob"))
                .andExpect(jsonPath("$.totals.deposits").value(0.00))
                .andExpect(jsonPath("$.totals.transfersIn").value(200.00))
                .andExpect(jsonPath("$.topCounterparties[0].username").value("alice"))
                .andExpect(jsonPath("$.topCounterparties[0].direction").value("IN"));
    }

    @Test
    void anonymousCallersAreSentToLogin() throws Exception {
        mockMvc.perform(get("/api/insights/summary"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }
}
