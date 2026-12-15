package com.example.bankapp.service;

import com.example.bankapp.MongoIntegrationTest;
import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.model.TransactionCategory;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountServiceTest extends MongoIntegrationTest {

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private Account alice;
    private Account bob;

    @BeforeEach
    void setUp() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        alice = accountRepository.save(new Account("alice", "x", new BigDecimal("500.00"), null));
        bob = accountRepository.save(new Account("bob", "x", new BigDecimal("100.00"), null));
    }

    @Test
    void transferMovesMoneyAndRecordsBothSides() {
        accountService.transferAmount(alice, "bob", new BigDecimal("125"));

        assertThat(balanceOf("alice")).isEqualTo("375.00");
        assertThat(balanceOf("bob")).isEqualTo("225.00");

        List<Transaction> aliceHistory = accountService.getTransactionHistory(alice);
        assertThat(aliceHistory).hasSize(1);
        Transaction out = aliceHistory.get(0);
        assertThat(out.getType()).isEqualTo("Transfer Out to bob");
        assertThat(out.getCategory()).isEqualTo(TransactionCategory.TRANSFER_OUT);
        assertThat(out.getCounterparty()).isEqualTo("bob");
        assertThat(out.getAmount()).isEqualTo("125.00");

        Transaction in = accountService.getTransactionHistory(bob).get(0);
        assertThat(in.getType()).isEqualTo("Transfer In from alice");
        assertThat(in.getCategory()).isEqualTo(TransactionCategory.TRANSFER_IN);
        assertThat(in.getCounterparty()).isEqualTo("alice");
    }

    @Test
    void transferWithInsufficientFundsChangesNothing() {
        assertThatThrownBy(() -> accountService.transferAmount(alice, "bob", new BigDecimal("500.01")))
                .hasMessage("Insufficient funds");

        assertThat(balanceOf("alice")).isEqualTo("500.00");
        assertThat(balanceOf("bob")).isEqualTo("100.00");
        assertThat(transactionRepository.count()).isZero();
    }

    @Test
    void transferToSelfIsRejected() {
        assertThatThrownBy(() -> accountService.transferAmount(alice, "alice", new BigDecimal("50")))
                .hasMessage("Cannot transfer to your own account");
        assertThat(balanceOf("alice")).isEqualTo("500.00");
        assertThat(transactionRepository.count()).isZero();
    }

    @Test
    void transferToUnknownRecipientRollsBackTheDebit() {
        assertThatThrownBy(() -> accountService.transferAmount(alice, "nobody-here", new BigDecimal("50")))
                .hasMessage("Recipient account not found");

        assertThat(balanceOf("alice")).isEqualTo("500.00");
        assertThat(transactionRepository.count()).isZero();
    }

    @Test
    void depositAndWithdrawUpdateBalanceAndHistoryNewestFirst() throws InterruptedException {
        accountService.deposit(alice, new BigDecimal("125"));
        Thread.sleep(5);
        accountService.withdraw(alice, new BigDecimal("75.5"));

        assertThat(balanceOf("alice")).isEqualTo("549.50");
        List<Transaction> history = accountService.getTransactionHistory(alice);
        assertThat(history).extracting(Transaction::getType).containsExactly("Withdrawal", "Deposit");
        assertThat(history).extracting(Transaction::getCategory)
                .containsExactly(TransactionCategory.WITHDRAWAL, TransactionCategory.DEPOSIT);
        assertThat(history.get(1).getAmount()).isEqualTo("125.00");
    }

    @Test
    void withdrawRejectsOverdraft() {
        assertThatThrownBy(() -> accountService.withdraw(alice, new BigDecimal("501")))
                .hasMessage("Insufficient funds");
        assertThat(balanceOf("alice")).isEqualTo("500.00");
        assertThat(transactionRepository.count()).isZero();
    }

    @Test
    void amountsThatRoundToZeroOrAreHugeAreRejected() {
        assertThatThrownBy(() -> accountService.deposit(alice, new BigDecimal("0.004")))
                .hasMessage("Amount must be at least $0.01");
        assertThatThrownBy(() -> accountService.deposit(alice, new BigDecimal("1E+1000000")))
                .hasMessage("Amount is too large");
        assertThat(balanceOf("alice")).isEqualTo("500.00");
        assertThat(transactionRepository.count()).isZero();
    }

    @Test
    void overlongUsernamesAreRejected() {
        assertThatThrownBy(() -> accountService.registerAccount("a".repeat(256), "pw"))
                .hasMessage("Username must be at most 255 characters");
    }

    @Test
    void usernamesAreUnique() {
        assertThatThrownBy(() -> accountService.registerAccount("alice", "pw"))
                .hasMessage("Username already exists");
        assertThatThrownBy(() -> accountRepository.insert(new Account("bob", "x", BigDecimal.ZERO, null)))
                .isInstanceOf(DuplicateKeyException.class);
    }

    private BigDecimal balanceOf(String username) {
        return accountRepository.findByUsername(username).orElseThrow().getBalance();
    }
}
