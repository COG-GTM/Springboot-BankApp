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

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceSelfTransferTest {

    private static final String SELF_TRANSFER_MESSAGE = "You cannot transfer to your own account";
    private static final BigDecimal AMOUNT = new BigDecimal("10.00");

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

    @ParameterizedTest
    @ValueSource(strings = {"alice", "ALICE", " Alice "})
    void transferToOwnUsernameIsRejectedWithoutChanges(String toUsername) {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> accountService.transferAmount(alice, toUsername, AMOUNT));

        assertEquals(SELF_TRANSFER_MESSAGE, ex.getMessage());
        assertEquals(new BigDecimal("100.00"), alice.getBalance());
        verifyNoInteractions(accountRepository, transactionRepository);
    }

    @Test
    void transferToNameResolvingToOwnAccountIsRejectedWithoutChanges() {
        when(accountRepository.findByUsername("álice")).thenReturn(Optional.of(alice));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> accountService.transferAmount(alice, "álice", AMOUNT));

        assertEquals(SELF_TRANSFER_MESSAGE, ex.getMessage());
        assertEquals(new BigDecimal("100.00"), alice.getBalance());
        verify(accountRepository, never()).save(any());
        verifyNoInteractions(transactionRepository);
    }

    @Test
    void transferToAnotherAccountStillSucceeds() {
        Account bob = account(2L, "bob", "0.00");
        when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(bob));

        accountService.transferAmount(alice, "bob", AMOUNT);

        assertEquals(new BigDecimal("90.00"), alice.getBalance());
        assertEquals(new BigDecimal("10.00"), bob.getBalance());
        verify(transactionRepository, times(2)).save(any());
    }

    private static Account account(Long id, String username, String balance) {
        Account account = new Account();
        account.setId(id);
        account.setUsername(username);
        account.setBalance(new BigDecimal(balance));
        return account;
    }
}
