package com.example.bankapp.service;

import com.example.bankapp.model.Account;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class AccountServiceSelfTransferTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @InjectMocks
    private AccountService accountService;

    private Account alice;

    @BeforeEach
    void setUp() {
        alice = new Account();
        alice.setId(1L);
        alice.setUsername("alice");
        alice.setBalance(new BigDecimal("100.00"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"alice", "ALICE", " Alice "})
    void transferToOwnAccountIsRejectedWithoutChanges(String toUsername) {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> accountService.transferAmount(alice, toUsername, new BigDecimal("10.00")));

        assertEquals("You cannot transfer to your own account", ex.getMessage());
        assertEquals(new BigDecimal("100.00"), alice.getBalance());
        verifyNoInteractions(accountRepository, transactionRepository);
    }
}
