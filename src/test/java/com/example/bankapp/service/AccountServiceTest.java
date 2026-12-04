package com.example.bankapp.service;

import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

    @BeforeEach
    void setUp() {
        alice = account(1L, "alice", "100.00");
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
    void withdrawingTheFullBalanceSucceeds() {
        accountService.withdraw(alice, new BigDecimal("100.00"));

        assertEquals(0, alice.getBalance().compareTo(BigDecimal.ZERO));
    }

    @Test
    void transferringTheFullBalanceSucceeds() {
        Account bob = account(2L, "bob", "0.00");
        when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(bob));

        accountService.transferAmount(alice, "bob", new BigDecimal("100.00"));

        assertEquals(0, alice.getBalance().compareTo(BigDecimal.ZERO));
        assertEquals(0, bob.getBalance().compareTo(new BigDecimal("100.00")));
    }

    @Test
    void dateRangeHistoryIncludesTransactionsOnTheEndDay() {
        LocalDate day = LocalDate.of(2026, 11, 18);
        Transaction onEndDay = new Transaction(BigDecimal.TEN, "Deposit", day.atTime(14, 30), alice);
        Transaction nextDay = new Transaction(BigDecimal.ONE, "Deposit", day.plusDays(1).atStartOfDay(), alice);
        when(transactionRepository.findByAccountId(1L)).thenReturn(List.of(onEndDay, nextDay));

        List<Transaction> result = accountService.getTransactionHistory(alice, day, day);

        assertEquals(List.of(onEndDay), result);
    }

    @Test
    void dateRangeHistoryIsInclusiveAndSortedOldestFirst() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 3);
        Transaction beforeRange = new Transaction(BigDecimal.ONE, "Deposit", LocalDateTime.of(2026, 10, 31, 23, 59), alice);
        Transaction lastMinute = new Transaction(BigDecimal.ONE, "Deposit", LocalDateTime.of(2026, 11, 3, 23, 59, 59), alice);
        Transaction firstMinute = new Transaction(BigDecimal.ONE, "Deposit", LocalDateTime.of(2026, 11, 1, 0, 0), alice);
        when(transactionRepository.findByAccountId(1L)).thenReturn(List.of(lastMinute, beforeRange, firstMinute));

        List<Transaction> result = accountService.getTransactionHistory(alice, from, to);

        assertEquals(List.of(firstMinute, lastMinute), result);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-50.00", "0"})
    void withdrawRejectsNonPositiveAmount(String amount) {
        assertThrows(RuntimeException.class, () -> accountService.withdraw(alice, new BigDecimal(amount)));

        assertEquals(0, alice.getBalance().compareTo(new BigDecimal("100.00")));
        verify(accountRepository, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-50.00", "0"})
    void depositRejectsNonPositiveAmount(String amount) {
        assertThrows(IllegalArgumentException.class, () -> accountService.deposit(alice, new BigDecimal(amount)));

        assertEquals(0, alice.getBalance().compareTo(new BigDecimal("100.00")));
        verify(accountRepository, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-50.00", "0"})
    void transferRejectsNonPositiveAmount(String amount) {
        Account bob = account(2L, "bob", "500.00");
        lenient().when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(bob));

        assertThrows(RuntimeException.class, () -> accountService.transferAmount(alice, "bob", new BigDecimal(amount)));

        assertEquals(0, alice.getBalance().compareTo(new BigDecimal("100.00")));
        assertEquals(0, bob.getBalance().compareTo(new BigDecimal("500.00")));
    }

    @Test
    void loadUserByUsernameThrowsUsernameNotFoundForUnknownUser() {
        when(accountRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class, () -> accountService.loadUserByUsername("ghost"));
    }
}
