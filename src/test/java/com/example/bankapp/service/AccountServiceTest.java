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
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @InjectMocks
    private AccountService accountService;

    private Account account;

    @BeforeEach
    void setUp() {
        account = account(1L, "alice", "100.00");
    }

    private static Account account(Long id, String username, String balance) {
        Account a = new Account();
        a.setId(id);
        a.setUsername(username);
        a.setBalance(new BigDecimal(balance));
        return a;
    }

    private Transaction txAt(LocalDateTime timestamp) {
        return new Transaction(BigDecimal.ONE, "Deposit", timestamp, account);
    }

    @Test
    void hasSufficientFundsIsTrueWhenBalanceEqualsAmount() {
        assertTrue(accountService.hasSufficientFunds(account, new BigDecimal("100.00")));
    }

    @Test
    void withdrawingTheFullBalanceSucceeds() {
        accountService.withdraw(account, new BigDecimal("100.00"));

        assertEquals(0, account.getBalance().compareTo(BigDecimal.ZERO));
    }

    @Test
    void transferringTheFullBalanceSucceeds() {
        Account bob = account(2L, "bob", "0.00");
        when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(bob));

        accountService.transferAmount(account, "bob", new BigDecimal("100.00"));

        assertEquals(0, account.getBalance().compareTo(BigDecimal.ZERO));
        assertEquals(0, bob.getBalance().compareTo(new BigDecimal("100.00")));
    }

    @Test
    void dateRangeHistoryIncludesTransactionsOnTheEndDate() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 30);
        Transaction onStart = txAt(from.atStartOfDay());
        Transaction onEndMorning = txAt(to.atTime(9, 30));
        Transaction onEndLastSecond = txAt(to.atTime(23, 59, 59));
        Transaction dayAfter = txAt(to.plusDays(1).atStartOfDay());
        Transaction dayBefore = txAt(from.minusDays(1).atTime(23, 59, 59));
        when(transactionRepository.findByAccountId(1L))
                .thenReturn(Arrays.asList(onEndLastSecond, dayAfter, onStart, dayBefore, onEndMorning));

        List<Transaction> result = accountService.getTransactionHistory(account, from, to);

        assertEquals(Arrays.asList(onStart, onEndMorning, onEndLastSecond), result);
    }

    @Test
    void singleDayRangeReturnsThatDaysTransactions() {
        LocalDate day = LocalDate.of(2026, 11, 18);
        Transaction midday = txAt(day.atTime(12, 0));
        when(transactionRepository.findByAccountId(1L)).thenReturn(Arrays.asList(midday));

        assertEquals(Arrays.asList(midday), accountService.getTransactionHistory(account, day, day));
    }

    @Test
    void openEndedRangeUpToLocalDateMaxReturnsTransactions() {
        Transaction tx = txAt(LocalDateTime.of(2026, 11, 18, 12, 0));
        when(transactionRepository.findByAccountId(1L)).thenReturn(Arrays.asList(tx));

        assertEquals(Arrays.asList(tx),
                accountService.getTransactionHistory(account, LocalDate.of(2026, 1, 1), LocalDate.MAX));
    }

    @Test
    void depositRejectsNegativeAmount() {
        assertThrows(IllegalArgumentException.class, () -> accountService.deposit(account, new BigDecimal("-50.00")));

        assertEquals(0, account.getBalance().compareTo(new BigDecimal("100.00")));
        verify(accountRepository, never()).save(any());
    }

    @Test
    void withdrawRejectsNegativeAmount() {
        assertThrows(IllegalArgumentException.class, () -> accountService.withdraw(account, new BigDecimal("-50.00")));

        assertEquals(0, account.getBalance().compareTo(new BigDecimal("100.00")));
        verify(accountRepository, never()).save(any());
    }

    @Test
    void transferRejectsNegativeAmount() {
        Account bob = account(2L, "bob", "500.00");
        lenient().when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(bob));

        assertThrows(IllegalArgumentException.class,
                () -> accountService.transferAmount(account, "bob", new BigDecimal("-50.00")));

        assertEquals(0, account.getBalance().compareTo(new BigDecimal("100.00")));
        assertEquals(0, bob.getBalance().compareTo(new BigDecimal("500.00")));
        verify(accountRepository, never()).save(any());
    }

    @Test
    void loadUserByUsernameThrowsUsernameNotFoundForUnknownUser() {
        when(accountRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class, () -> accountService.loadUserByUsername("ghost"));
    }
}
