package com.example.bankapp.service;

import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

@ExtendWith(MockitoExtension.class)
class AccountServiceTransferTest {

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
        alice = account(1L, "alice", "10000.00");
        bob = account(2L, "bob", "100.00");
    }

    @Test
    void transferMovesFundsAndRecordsMemo() {
        when(transactionRepository.findByAccountId(1L)).thenReturn(List.of());
        when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(bob));

        accountService.transferAmount(alice, "bob", new BigDecimal("250.00"), "Rent share");

        assertEquals(new BigDecimal("9750.00"), alice.getBalance());
        assertEquals(new BigDecimal("350.00"), bob.getBalance());

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository, times(2)).save(captor.capture());
        assertEquals("Rent share", captor.getAllValues().get(0).getMemo());
        assertEquals("Rent share", captor.getAllValues().get(1).getMemo());
    }

    @Test
    void transferOverDailyLimitIsRejected() {
        Transaction earlier = new Transaction(new BigDecimal("4900.00"), "Transfer Out to bob",
                LocalDateTime.now(), alice);
        when(transactionRepository.findByAccountId(1L)).thenReturn(List.of(earlier));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> accountService.transferAmount(alice, "bob", new BigDecimal("200.00"), null));

        assertEquals("Daily transfer limit of $5000.00 exceeded", ex.getMessage());
        verify(accountRepository, never()).save(any());
    }

    @Test
    void transferWithInsufficientFundsIsRejected() {
        assertThrows(RuntimeException.class,
                () -> accountService.transferAmount(bob, "alice", new BigDecimal("500.00"), null));
        verify(accountRepository, never()).save(any());
    }

    private static Account account(Long id, String username, String balance) {
        Account account = new Account();
        account.setId(id);
        account.setUsername(username);
        account.setBalance(new BigDecimal(balance));
        return account;
    }
}
