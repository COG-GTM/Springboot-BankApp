package com.example.bankapp.controller;

import com.example.bankapp.model.Account;
import com.example.bankapp.service.AccountService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BankControllerTest {

    @Mock
    private AccountService accountService;

    @InjectMocks
    private BankController bankController;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rejectedDepositShowsErrorOnDashboard() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("alice", "pw"));
        Account alice = new Account();
        alice.setUsername("alice");
        BigDecimal amount = new BigDecimal("-20");
        when(accountService.findAccountByUsername("alice")).thenReturn(alice);
        doThrow(new RuntimeException("Amount must be greater than zero")).when(accountService).deposit(alice, amount);
        Model model = new ExtendedModelMap();

        String view = bankController.deposit(amount, model);

        assertEquals("dashboard", view);
        assertEquals("Amount must be greater than zero", model.getAttribute("error"));
        assertSame(alice, model.getAttribute("account"));
    }
}
