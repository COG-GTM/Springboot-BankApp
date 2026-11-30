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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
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

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private AccountService accountService;

    private static Account account(long id, String username, String balance) {
        Account account = new Account();
        account.setId(id);
        account.setUsername(username);
        account.setBalance(new BigDecimal(balance));
        return account;
    }

    @Test
    void hasSufficientFundsIsTrueWhenBalanceEqualsAmount() {
        assertTrue(accountService.hasSufficientFunds(account(1L, "alice", "100.00"), new BigDecimal("100.00")));
    }

    @Test
    void withdrawingEntireBalanceSucceeds() {
        Account alice = account(1L, "alice", "100.00");

        assertDoesNotThrow(() -> accountService.withdraw(alice, new BigDecimal("100.00")));
        assertEquals(0, alice.getBalance().compareTo(BigDecimal.ZERO));
    }

    @Test
    void dateRangeHistoryIncludesTransactionsOnTheEndDay() {
        Account alice = account(1L, "alice", "0.00");
        Transaction onEndDay = new Transaction(new BigDecimal("10.00"), "Deposit",
                LocalDateTime.of(2026, 11, 30, 12, 0), alice);
        when(transactionRepository.findByAccountId(1L)).thenReturn(List.of(onEndDay));

        List<Transaction> history = accountService.getTransactionHistory(alice,
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));

        assertEquals(List.of(onEndDay), history);
    }

    @Test
    void transferWithNegativeAmountIsRejected() {
        Account alice = account(1L, "alice", "100.00");
        Account bob = account(2L, "bob", "500.00");
        lenient().when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(bob));

        assertThrows(RuntimeException.class,
                () -> accountService.transferAmount(alice, "bob", new BigDecimal("-50.00")));
        assertEquals(new BigDecimal("100.00"), alice.getBalance());
        assertEquals(new BigDecimal("500.00"), bob.getBalance());
    }

    @Test
    void withdrawWithNegativeAmountIsRejected() {
        Account alice = account(1L, "alice", "100.00");

        assertThrows(RuntimeException.class,
                () -> accountService.withdraw(alice, new BigDecimal("-50.00")));
        assertEquals(new BigDecimal("100.00"), alice.getBalance());
        verify(accountRepository, never()).save(any());
    }

    @Test
    void depositWithNegativeAmountIsRejected() {
        Account alice = account(1L, "alice", "100.00");

        assertThrows(RuntimeException.class,
                () -> accountService.deposit(alice, new BigDecimal("-50.00")));
        assertEquals(new BigDecimal("100.00"), alice.getBalance());
        verify(accountRepository, never()).save(any());
    }

    @Test
    void loadUserByUsernameThrowsUsernameNotFoundForUnknownUser() {
        when(accountRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class, () -> accountService.loadUserByUsername("ghost"));
    }
}
