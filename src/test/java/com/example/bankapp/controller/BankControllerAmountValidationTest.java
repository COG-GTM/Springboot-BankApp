package com.example.bankapp.controller;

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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@WithMockUser(username = "alice")
class BankControllerAmountValidationTest {

    private static final String ERROR = "Amount must be greater than zero";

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
        Account alice = accountService.registerAccount("alice", "test-only");
        accountService.registerAccount("bob", "test-only");
        accountService.deposit(alice, new BigDecimal("100.00"));
    }

    @Test
    void zeroDepositShowsErrorOnDashboard() throws Exception {
        mockMvc.perform(post("/deposit").param("amount", "0"))
                .andExpect(status().isOk())
                .andExpect(view().name("dashboard"))
                .andExpect(model().attribute("error", ERROR));

        assertNothingChanged();
    }

    @Test
    void negativeWithdrawShowsErrorOnDashboard() throws Exception {
        mockMvc.perform(post("/withdraw").param("amount", "-10"))
                .andExpect(status().isOk())
                .andExpect(view().name("dashboard"))
                .andExpect(model().attribute("error", ERROR));

        assertNothingChanged();
    }

    @Test
    void negativeTransferShowsErrorOnDashboard() throws Exception {
        mockMvc.perform(post("/transfer").param("toUsername", "bob").param("amount", "-25"))
                .andExpect(status().isOk())
                .andExpect(view().name("dashboard"))
                .andExpect(model().attribute("error", ERROR));

        assertNothingChanged();
        assertThat(accountService.findAccountByUsername("bob").getBalance()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void positiveDepositStillRedirects() throws Exception {
        mockMvc.perform(post("/deposit").param("amount", "5"))
                .andExpect(status().is3xxRedirection());

        assertThat(accountService.findAccountByUsername("alice").getBalance()).isEqualByComparingTo("105.00");
    }

    private void assertNothingChanged() {
        Account alice = accountService.findAccountByUsername("alice");
        assertThat(alice.getBalance()).isEqualByComparingTo("100.00");
        assertThat(transactionRepository.findByAccountId(alice.getId())).hasSize(1);
    }
}
