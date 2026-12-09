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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
        account = new Account();
        account.setId(1L);
        account.setUsername("alice");
        account.setBalance(new BigDecimal("100.00"));
    }

    @Test
    void hasSufficientFundsWhenBalanceEqualsAmount() {
        assertTrue(accountService.hasSufficientFunds(account, new BigDecimal("100.00")));
    }

    @Test
    void withdrawEntireBalanceSucceeds() {
        accountService.withdraw(account, new BigDecimal("100.00"));

        assertEquals(0, account.getBalance().compareTo(BigDecimal.ZERO));
    }

    @Test
    void transferEntireBalanceSucceeds() {
        Account bob = new Account();
        bob.setUsername("bob");
        bob.setBalance(BigDecimal.ZERO);
        when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(bob));

        accountService.transferAmount(account, "bob", new BigDecimal("100.00"));

        assertEquals(0, account.getBalance().compareTo(BigDecimal.ZERO));
        assertEquals(0, bob.getBalance().compareTo(new BigDecimal("100.00")));
    }

    @Test
    void transactionHistoryIncludesTransactionsOnTheEndDate() {
        LocalDate day = LocalDate.of(2026, 12, 1);
        Transaction onEndDate = new Transaction(BigDecimal.TEN, "Deposit", day.atTime(14, 30), account);
        Transaction nextDay = new Transaction(BigDecimal.ONE, "Deposit", day.plusDays(1).atStartOfDay(), account);
        when(transactionRepository.findByAccountId(1L)).thenReturn(List.of(nextDay, onEndDate));

        List<Transaction> result = accountService.getTransactionHistory(account, day, day);

        assertEquals(List.of(onEndDate), result);
    }

    @Test
    void transactionHistoryIncludesLastMomentOfEndDate() {
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 3);
        Transaction first = new Transaction(BigDecimal.ONE, "Deposit", from.atStartOfDay(), account);
        Transaction last = new Transaction(BigDecimal.TEN, "Withdrawal", LocalDateTime.of(2026, 12, 3, 23, 59, 59), account);
        when(transactionRepository.findByAccountId(1L)).thenReturn(List.of(last, first));

        List<Transaction> result = accountService.getTransactionHistory(account, from, to);

        assertEquals(List.of(first, last), result);
    }

    @Test
    void transactionHistoryAcceptsMaxEndDate() {
        Transaction t = new Transaction(BigDecimal.ONE, "Deposit", LocalDateTime.of(2026, 12, 1, 9, 0), account);
        when(transactionRepository.findByAccountId(1L)).thenReturn(List.of(t));

        List<Transaction> result = accountService.getTransactionHistory(account, LocalDate.of(2026, 1, 1), LocalDate.MAX);

        assertEquals(List.of(t), result);
    }

    @Test
    void loadUserByUsernameThrowsUsernameNotFoundForUnknownUser() {
        when(accountRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class, () -> accountService.loadUserByUsername("ghost"));
    }
}
