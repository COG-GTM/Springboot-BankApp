package com.example.bankapp.service;

import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @InjectMocks
    private AccountService accountService;

    private Account alice;
    private Account bob;

    @BeforeEach
    void setUp() {
        alice = account(1L, "alice", "100.00");
        bob = account(2L, "bob", "50.00");
    }

    private static Account account(Long id, String username, String balance) {
        Account account = new Account();
        account.setId(id);
        account.setUsername(username);
        account.setBalance(new BigDecimal(balance));
        return account;
    }

    @Test
    void hasSufficientFundsIsTrueWhenBalanceEqualsAmount() {
        assertTrue(accountService.hasSufficientFunds(alice, new BigDecimal("100.00")));
    }

    @Test
    void withdrawingTheEntireBalanceSucceeds() {
        accountService.withdraw(alice, new BigDecimal("100.00"));

        assertEquals(0, alice.getBalance().compareTo(BigDecimal.ZERO));
    }

    @Test
    void transferringTheEntireBalanceSucceeds() {
        when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(bob));

        accountService.transferAmount(alice, "bob", new BigDecimal("100.00"));

        assertEquals(0, alice.getBalance().compareTo(BigDecimal.ZERO));
        assertEquals(0, bob.getBalance().compareTo(new BigDecimal("150.00")));
    }

    @Test
    void transactionHistoryRangeIncludesTheEndDay() {
        Transaction before = new Transaction(BigDecimal.ONE, "Deposit", LocalDateTime.of(2026, 1, 9, 23, 59), alice);
        Transaction onStartDay = new Transaction(BigDecimal.ONE, "Deposit", LocalDateTime.of(2026, 1, 10, 0, 0), alice);
        Transaction onEndDay = new Transaction(BigDecimal.ONE, "Deposit", LocalDateTime.of(2026, 1, 12, 15, 30), alice);
        Transaction after = new Transaction(BigDecimal.ONE, "Deposit", LocalDateTime.of(2026, 1, 13, 0, 0), alice);
        when(transactionRepository.findByAccountId(1L)).thenReturn(List.of(after, onEndDay, before, onStartDay));

        List<Transaction> result = accountService.getTransactionHistory(
                alice, LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 12));

        assertEquals(List.of(onStartDay, onEndDay), result);
    }

    @Test
    void transactionHistoryRangeAcceptsMaxEndDate() {
        Transaction onStartDay = new Transaction(BigDecimal.ONE, "Deposit", LocalDateTime.of(2026, 1, 10, 9, 0), alice);
        when(transactionRepository.findByAccountId(1L)).thenReturn(List.of(onStartDay));

        assertEquals(List.of(onStartDay),
                accountService.getTransactionHistory(alice, LocalDate.of(2026, 1, 10), LocalDate.MAX));
    }

    @Test
    void loadUserByUsernameThrowsUsernameNotFoundForUnknownUser() {
        when(accountRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class, () -> accountService.loadUserByUsername("ghost"));
    }

    @Test
    void transferRejectsNegativeAmount() {
        lenient().when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(bob));

        assertThrows(RuntimeException.class,
                () -> accountService.transferAmount(alice, "bob", new BigDecimal("-30.00")));

        assertEquals(0, alice.getBalance().compareTo(new BigDecimal("100.00")));
        assertEquals(0, bob.getBalance().compareTo(new BigDecimal("50.00")));
        verify(accountRepository, never()).save(any());
    }

    @Test
    void withdrawRejectsNegativeAmount() {
        assertThrows(RuntimeException.class, () -> accountService.withdraw(alice, new BigDecimal("-30.00")));

        assertEquals(0, alice.getBalance().compareTo(new BigDecimal("100.00")));
        verify(accountRepository, never()).save(any());
    }

    @Test
    void depositRejectsNegativeAmount() {
        assertThrows(RuntimeException.class, () -> accountService.deposit(alice, new BigDecimal("-30.00")));

        assertEquals(0, alice.getBalance().compareTo(new BigDecimal("100.00")));
        verify(accountRepository, never()).save(any());
    }
}
