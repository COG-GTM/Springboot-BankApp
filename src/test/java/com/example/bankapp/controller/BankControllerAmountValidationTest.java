package com.example.bankapp.controller;

import com.example.bankapp.config.SecurityConfig;
import com.example.bankapp.model.Account;
import com.example.bankapp.service.AccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(BankController.class)
@Import(SecurityConfig.class)
@WithMockUser(username = "mallory")
class BankControllerAmountValidationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AccountService accountService;

    private final Account mallory = new Account();

    @BeforeEach
    void setUp() {
        mallory.setUsername("mallory");
        mallory.setBalance(new BigDecimal("100.00"));
        when(accountService.findAccountByUsername("mallory")).thenReturn(mallory);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-500", "0"})
    void transferRejectsNonPositiveAmount(String amount) throws Exception {
        mockMvc.perform(post("/transfer").param("toUsername", "bob").param("amount", amount))
                .andExpect(status().isOk())
                .andExpect(view().name("dashboard"))
                .andExpect(model().attribute("error", "Amount must be positive"))
                .andExpect(content().string(containsString("Amount must be positive")));

        verify(accountService, never()).transferAmount(any(), anyString(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-500", "0"})
    void withdrawRejectsNonPositiveAmount(String amount) throws Exception {
        mockMvc.perform(post("/withdraw").param("amount", amount))
                .andExpect(status().isOk())
                .andExpect(view().name("dashboard"))
                .andExpect(model().attribute("error", "Amount must be positive"))
                .andExpect(content().string(containsString("Amount must be positive")));

        verify(accountService, never()).withdraw(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-500", "0"})
    void depositRejectsNonPositiveAmount(String amount) throws Exception {
        mockMvc.perform(post("/deposit").param("amount", amount))
                .andExpect(status().isOk())
                .andExpect(view().name("dashboard"))
                .andExpect(model().attribute("error", "Amount must be positive"))
                .andExpect(content().string(containsString("Amount must be positive")));

        verify(accountService, never()).deposit(any(), any());
    }

    @Test
    void positiveTransferIsAccepted() throws Exception {
        mockMvc.perform(post("/transfer").param("toUsername", "bob").param("amount", "40.00"))
                .andExpect(redirectedUrl("/dashboard"));

        verify(accountService).transferAmount(mallory, "bob", new BigDecimal("40.00"));
    }
}
