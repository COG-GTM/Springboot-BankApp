package com.example.bankapp.service;

import com.example.bankapp.model.Account;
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
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AccountServiceAmountValidationTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @InjectMocks
    private AccountService accountService;

    private Account mallory;
    private Account bob;

    @BeforeEach
    void setUp() {
        mallory = new Account();
        mallory.setUsername("mallory");
        mallory.setBalance(new BigDecimal("100.00"));

        bob = new Account();
        bob.setUsername("bob");
        bob.setBalance(new BigDecimal("1000.00"));
        when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(bob));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-500", "0", "-0.01"})
    void transferRejectsNonPositiveAmountAndLeavesBalancesUnchanged(String amount) {
        assertThrows(IllegalArgumentException.class,
                () -> accountService.transferAmount(mallory, "bob", new BigDecimal(amount)));

        assertEquals(new BigDecimal("100.00"), mallory.getBalance());
        assertEquals(new BigDecimal("1000.00"), bob.getBalance());
        verify(accountRepository, never()).save(any());
        verify(transactionRepository, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-500", "0", "-0.01"})
    void withdrawRejectsNonPositiveAmountAndLeavesBalanceUnchanged(String amount) {
        assertThrows(IllegalArgumentException.class,
                () -> accountService.withdraw(mallory, new BigDecimal(amount)));

        assertEquals(new BigDecimal("100.00"), mallory.getBalance());
        verify(accountRepository, never()).save(any());
        verify(transactionRepository, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-500", "0", "-0.01"})
    void depositRejectsNonPositiveAmountAndLeavesBalanceUnchanged(String amount) {
        assertThrows(IllegalArgumentException.class,
                () -> accountService.deposit(mallory, new BigDecimal(amount)));

        assertEquals(new BigDecimal("100.00"), mallory.getBalance());
        verify(accountRepository, never()).save(any());
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void nullAmountIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> accountService.deposit(mallory, null));
        assertThrows(IllegalArgumentException.class, () -> accountService.withdraw(mallory, null));
        assertThrows(IllegalArgumentException.class, () -> accountService.transferAmount(mallory, "bob", null));
        verify(accountRepository, never()).save(any());
    }

    @Test
    void positiveTransferStillMovesFunds() {
        accountService.transferAmount(mallory, "bob", new BigDecimal("40.00"));

        assertEquals(new BigDecimal("60.00"), mallory.getBalance());
        assertEquals(new BigDecimal("1040.00"), bob.getBalance());
    }
}
