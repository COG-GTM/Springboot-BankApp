package com.example.bankapp.service;

import com.example.bankapp.MongoIntegrationTest;
import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

/**
 * Proves transfers are atomic: the failure is injected after both balances have been updated
 * inside the transaction and after the sender's history entry was written, so a non-transactional
 * implementation would leave alice debited, bob credited and a dangling history row.
 */
class AccountServiceTransferRollbackTest extends MongoIntegrationTest {

    @MockBean
    private TransactionRepository transactionRepository;

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private MongoTemplate mongoTemplate;

    private Account alice;

    @BeforeEach
    void setUp() {
        mongoTemplate.remove(new Query(), Transaction.class);
        accountRepository.deleteAll();
        alice = accountRepository.save(new Account("alice", "x", new BigDecimal("500.00"), null));
        accountRepository.save(new Account("bob", "x", new BigDecimal("100.00"), null));
    }

    @Test
    void failedTransferChangesNeitherBalance() {
        doAnswer(invocation -> mongoTemplate.save(invocation.getArgument(0, Transaction.class)))
                .doThrow(new DataAccessResourceFailureException("simulated failure writing history"))
                .when(transactionRepository).save(any(Transaction.class));

        assertThatThrownBy(() -> accountService.transferAmount(alice, "bob", new BigDecimal("200")))
                .isInstanceOf(DataAccessResourceFailureException.class);

        assertThat(accountRepository.findByUsername("alice").orElseThrow().getBalance()).isEqualTo("500.00");
        assertThat(accountRepository.findByUsername("bob").orElseThrow().getBalance()).isEqualTo("100.00");
        assertThat(mongoTemplate.count(new Query(), Transaction.class)).isZero();
    }
}
