package com.example.bankapp.service;

import com.example.bankapp.model.Account;
import com.example.bankapp.model.OwnTransferDirection;
import com.example.bankapp.model.SavingsAccount;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.SavingsAccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountServiceOwnTransferTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private SavingsAccountRepository savingsAccountRepository;

    @InjectMocks
    private AccountService accountService;

    private Account owner;
    private SavingsAccount savings;

    @BeforeEach
    void setUp() {
        owner = new Account();
        owner.setId(1L);
        owner.setUsername("alice");
        owner.setBalance(new BigDecimal("100.00"));
        savings = new SavingsAccount(owner);
        savings.setBalance(new BigDecimal("50.00"));
    }

    @Test
    void openSavingsAccountCreatesZeroBalanceAccountForOwner() {
        when(savingsAccountRepository.findByOwnerId(1L)).thenReturn(Optional.empty());
        when(savingsAccountRepository.save(any(SavingsAccount.class))).thenAnswer(inv -> inv.getArgument(0));

        SavingsAccount opened = accountService.openSavingsAccount(owner);

        assertSame(owner, opened.getOwner());
        assertEquals(0, opened.getBalance().compareTo(BigDecimal.ZERO));
    }

    @Test
    void openSavingsAccountRejectsSecondAccount() {
        when(savingsAccountRepository.findByOwnerId(1L)).thenReturn(Optional.of(savings));

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> accountService.openSavingsAccount(owner));

        assertEquals("You already have a Savings account", e.getMessage());
        verify(savingsAccountRepository, never()).save(any());
    }

    @Test
    void openSavingsAccountTranslatesConcurrentDuplicateIntoFriendlyError() {
        when(savingsAccountRepository.findByOwnerId(1L)).thenReturn(Optional.empty());
        when(savingsAccountRepository.save(any(SavingsAccount.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry '1' for key 'savings_account.UK_owner'"));

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> accountService.openSavingsAccount(owner));

        assertEquals("You already have a Savings account", e.getMessage());
    }

    @Test
    void checkingToSavingsMovesMoneyAndRecordsTransferOut() {
        when(savingsAccountRepository.findByOwnerId(1L)).thenReturn(Optional.of(savings));

        accountService.transferBetweenOwnAccounts(owner, OwnTransferDirection.CHECKING_TO_SAVINGS, new BigDecimal("30.00"));

        assertEquals(new BigDecimal("70.00"), owner.getBalance());
        assertEquals(new BigDecimal("80.00"), savings.getBalance());
        verify(accountRepository).save(owner);
        verify(savingsAccountRepository).save(savings);
        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(captor.capture());
        assertEquals("Transfer Out to Savings", captor.getValue().getType());
        assertEquals(new BigDecimal("30.00"), captor.getValue().getAmount());
        assertSame(owner, captor.getValue().getAccount());
    }

    @Test
    void savingsToCheckingMovesMoneyAndRecordsTransferIn() {
        when(savingsAccountRepository.findByOwnerId(1L)).thenReturn(Optional.of(savings));

        accountService.transferBetweenOwnAccounts(owner, OwnTransferDirection.SAVINGS_TO_CHECKING, new BigDecimal("50.00"));

        assertEquals(new BigDecimal("150.00"), owner.getBalance());
        assertEquals(new BigDecimal("0.00"), savings.getBalance());
        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(captor.capture());
        assertEquals("Transfer In from Savings", captor.getValue().getType());
    }

    @Test
    void transferRejectsInsufficientFundsInSourceAccount() {
        when(savingsAccountRepository.findByOwnerId(1L)).thenReturn(Optional.of(savings));
        BigDecimal amount = new BigDecimal("50.01");

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> accountService.transferBetweenOwnAccounts(owner, OwnTransferDirection.SAVINGS_TO_CHECKING, amount));

        assertEquals("Insufficient funds", e.getMessage());
        assertEquals(new BigDecimal("100.00"), owner.getBalance());
        assertEquals(new BigDecimal("50.00"), savings.getBalance());
        verifyNoInteractions(accountRepository, transactionRepository);
    }

    @Test
    void transferRejectsZeroNegativeAndMissingAmounts() {
        for (BigDecimal amount : new BigDecimal[]{BigDecimal.ZERO, new BigDecimal("-5"), null}) {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> accountService.transferBetweenOwnAccounts(owner, OwnTransferDirection.CHECKING_TO_SAVINGS, amount));
            assertEquals("Amount must be greater than zero", e.getMessage());
        }
        verifyNoInteractions(accountRepository, savingsAccountRepository, transactionRepository);
    }

    @Test
    void transferRejectsFractionalCents() {
        BigDecimal amount = new BigDecimal("0.005");

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> accountService.transferBetweenOwnAccounts(owner, OwnTransferDirection.CHECKING_TO_SAVINGS, amount));

        assertEquals("Amount can have at most two decimal places", e.getMessage());
        verifyNoInteractions(accountRepository, savingsAccountRepository, transactionRepository);
    }

    @Test
    void transferAcceptsWholeAmountsWithTrailingZeros() {
        when(savingsAccountRepository.findByOwnerId(1L)).thenReturn(Optional.of(savings));

        accountService.transferBetweenOwnAccounts(owner, OwnTransferDirection.CHECKING_TO_SAVINGS, new BigDecimal("10.000"));

        assertEquals(0, new BigDecimal("90").compareTo(owner.getBalance()));
    }

    @Test
    void transferRequiresAnOpenSavingsAccount() {
        when(savingsAccountRepository.findByOwnerId(1L)).thenReturn(Optional.empty());
        BigDecimal amount = new BigDecimal("10.00");

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> accountService.transferBetweenOwnAccounts(owner, OwnTransferDirection.CHECKING_TO_SAVINGS, amount));

        assertEquals("Open a Savings account first", e.getMessage());
        assertEquals(new BigDecimal("100.00"), owner.getBalance());
    }
}
