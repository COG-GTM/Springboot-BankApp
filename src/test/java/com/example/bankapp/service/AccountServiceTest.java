package com.example.bankapp.service;

import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @InjectMocks
    private AccountService accountService;

    private Account account(long id, String username, String balance) {
        Account account = new Account();
        account.setId(id);
        account.setUsername(username);
        account.setBalance(new BigDecimal(balance));
        return account;
    }

    @Test
    void withdrawingTheEntireBalanceSucceeds() {
        Account alice = account(1L, "alice", "100.00");

        accountService.withdraw(alice, new BigDecimal("100.00"));

        assertEquals(0, alice.getBalance().compareTo(BigDecimal.ZERO));
    }

    @Test
    void transferringTheEntireBalanceSucceeds() {
        Account alice = account(1L, "alice", "50.00");
        Account bob = account(2L, "bob", "0.00");
        when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(bob));

        accountService.transferAmount(alice, "bob", new BigDecimal("50.00"));

        assertEquals(0, alice.getBalance().compareTo(BigDecimal.ZERO));
        assertEquals(0, bob.getBalance().compareTo(new BigDecimal("50.00")));
    }

    @Test
    void dateRangeHistoryIncludesTransactionsOnTheEndDate() {
        Account alice = account(1L, "alice", "0.00");
        Transaction onStart = new Transaction(BigDecimal.ONE, "Deposit", LocalDateTime.of(2026, 3, 1, 9, 0), alice);
        Transaction onEnd = new Transaction(BigDecimal.TEN, "Deposit", LocalDateTime.of(2026, 3, 31, 15, 30), alice);
        Transaction after = new Transaction(BigDecimal.TEN, "Deposit", LocalDateTime.of(2026, 4, 1, 0, 0), alice);
        when(transactionRepository.findByAccountId(1L)).thenReturn(List.of(after, onEnd, onStart));

        List<Transaction> history = accountService.getTransactionHistory(
                alice, LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31));

        assertEquals(List.of(onStart, onEnd), history);
    }

    @Test
    void loadUserByUsernameThrowsUsernameNotFoundForUnknownUser() {
        when(accountRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class, () -> accountService.loadUserByUsername("ghost"));
    }

    @Test
    void transferWithNegativeAmountIsRejectedAndLeavesBalancesUnchanged() {
        Account alice = account(1L, "alice", "10.00");
        Account bob = account(2L, "bob", "500.00");
        lenient().when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(bob));

        assertThrows(RuntimeException.class,
                () -> accountService.transferAmount(alice, "bob", new BigDecimal("-100.00")));

        assertEquals(0, alice.getBalance().compareTo(new BigDecimal("10.00")));
        assertEquals(0, bob.getBalance().compareTo(new BigDecimal("500.00")));
    }

    @Test
    void depositWithNegativeAmountIsRejected() {
        Account alice = account(1L, "alice", "10.00");

        assertThrows(RuntimeException.class, () -> accountService.deposit(alice, new BigDecimal("-5.00")));

        assertEquals(0, alice.getBalance().compareTo(new BigDecimal("10.00")));
    }

    @Test
    void withdrawWithNegativeAmountIsRejected() {
        Account alice = account(1L, "alice", "10.00");

        assertThrows(RuntimeException.class, () -> accountService.withdraw(alice, new BigDecimal("-5.00")));

        assertEquals(0, alice.getBalance().compareTo(new BigDecimal("10.00")));
    }

    @Test
    void dateRangeHistoryAcceptsMaxEndDate() {
        Account alice = account(1L, "alice", "0.00");
        Transaction deposit = new Transaction(BigDecimal.ONE, "Deposit", LocalDateTime.of(2026, 3, 1, 9, 0), alice);
        when(transactionRepository.findByAccountId(1L)).thenReturn(List.of(deposit));

        List<Transaction> history = accountService.getTransactionHistory(alice, LocalDate.of(2026, 1, 1), LocalDate.MAX);

        assertEquals(List.of(deposit), history);
    }
}
