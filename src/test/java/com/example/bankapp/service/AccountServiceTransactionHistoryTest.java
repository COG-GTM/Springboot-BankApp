package com.example.bankapp.service;

import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTransactionHistoryTest {

    @Mock
    private TransactionRepository transactionRepository;

    @InjectMocks
    private AccountService accountService;

    @Test
    void getTransactionHistoryUsesNewestFirstQuery() {
        Account account = new Account();
        account.setId(42L);
        List<Transaction> ordered = List.of(new Transaction(), new Transaction());
        when(transactionRepository.findByAccountIdOrderByTimestampDescIdDesc(42L)).thenReturn(ordered);

        assertThat(accountService.getTransactionHistory(account)).isSameAs(ordered);
        verify(transactionRepository).findByAccountIdOrderByTimestampDescIdDesc(42L);
    }
}
