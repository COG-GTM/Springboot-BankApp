package com.example.bankapp.controller;

import com.example.bankapp.model.Account;
import com.example.bankapp.model.SavingsAccount;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.SavingsAccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@WithMockUser(username = "carol")
class OwnAccountTransferIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private SavingsAccountRepository savingsAccountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private Account carol;

    @BeforeEach
    void setUp() {
        transactionRepository.deleteAll();
        savingsAccountRepository.deleteAll();
        accountRepository.deleteAll();
        carol = new Account();
        carol.setUsername("carol");
        carol.setPassword("not-used");
        carol.setBalance(new BigDecimal("200.00"));
        carol = accountRepository.save(carol);
    }

    @Test
    void openSavingsThenMoveMoneyBothWays() throws Exception {
        mockMvc.perform(post("/savings/open")).andExpect(redirectedUrl("/dashboard"));

        mockMvc.perform(post("/transfer/own").param("direction", "CHECKING_TO_SAVINGS").param("amount", "75.50"))
                .andExpect(redirectedUrl("/dashboard"));
        mockMvc.perform(post("/transfer/own").param("direction", "SAVINGS_TO_CHECKING").param("amount", "25.50"))
                .andExpect(redirectedUrl("/dashboard"));

        SavingsAccount savings = savingsAccountRepository.findByOwnerId(carol.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("50.00").compareTo(savings.getBalance()));
        assertEquals(0, new BigDecimal("150.00").compareTo(accountRepository.findById(carol.getId()).orElseThrow().getBalance()));
        assertEquals(2, transactionRepository.findByAccountId(carol.getId()).size());
    }

    @Test
    void secondSavingsAccountIsRejected() throws Exception {
        mockMvc.perform(post("/savings/open")).andExpect(redirectedUrl("/dashboard"));

        mockMvc.perform(post("/savings/open"))
                .andExpect(status().isOk())
                .andExpect(view().name("dashboard"))
                .andExpect(model().attribute("error", "You already have a Savings account"));
        assertEquals(1, savingsAccountRepository.count());
    }

    @Test
    void overdrawingSavingsShowsErrorAndChangesNothing() throws Exception {
        mockMvc.perform(post("/savings/open")).andExpect(redirectedUrl("/dashboard"));

        mockMvc.perform(post("/transfer/own").param("direction", "SAVINGS_TO_CHECKING").param("amount", "1.00"))
                .andExpect(view().name("dashboard"))
                .andExpect(model().attribute("error", "Insufficient funds"));

        assertEquals(0, new BigDecimal("200.00").compareTo(accountRepository.findById(carol.getId()).orElseThrow().getBalance()));
        assertEquals(0, transactionRepository.findByAccountId(carol.getId()).size());
    }

    @Test
    void transferWithoutSavingsAccountShowsError() throws Exception {
        mockMvc.perform(post("/transfer/own").param("direction", "CHECKING_TO_SAVINGS").param("amount", "10.00"))
                .andExpect(view().name("dashboard"))
                .andExpect(model().attribute("error", "Open a Savings account first"));
    }
}
