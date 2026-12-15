package com.example.bankapp.service;

import com.example.bankapp.MongoContainerTestBase;
import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.model.TransactionCategory;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;

@SpringBootTest
class AccountServiceTransferTest extends MongoContainerTestBase {

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountRepository accountRepository;

    @SpyBean
    private TransactionRepository transactionRepository;

    private Account alice;
    private Account bob;

    @BeforeEach
    void setUp() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        alice = accountService.registerAccount("alice", "pw");
        bob = accountService.registerAccount("bob", "pw");
        accountService.deposit(alice, new BigDecimal("500.00"));
    }

    @Test
    void transferMovesMoneyAndRecordsBothSides() {
        accountService.transferAmount(alice, "bob", new BigDecimal("200.00"));

        assertThat(balanceOf("alice")).isEqualByComparingTo("300.00");
        assertThat(balanceOf("bob")).isEqualByComparingTo("200.00");

        List<Transaction> aliceHistory = accountService.getTransactionHistory(alice);
        assertThat(aliceHistory).extracting(Transaction::getType)
                .containsExactly("Transfer Out to bob", "Deposit");
        Transaction out = aliceHistory.get(0);
        assertThat(out.getCategory()).isEqualTo(TransactionCategory.TRANSFER_OUT);
        assertThat(out.getCounterparty()).isEqualTo("bob");

        Transaction in = accountService.getTransactionHistory(bob).get(0);
        assertThat(in.getType()).isEqualTo("Transfer In from alice");
        assertThat(in.getCategory()).isEqualTo(TransactionCategory.TRANSFER_IN);
        assertThat(in.getCounterparty()).isEqualTo("alice");
    }

    @Test
    void rejectsSubCentNonPositiveAndOversizedAmountsWithoutTouchingBalances() {
        Account empty = accountService.registerAccount("carol", "pw");
        for (String amount : List.of("0.004", "0", "-5", "1E+1000000000", "1000000000.01")) {
            assertThatThrownBy(() -> accountService.withdraw(empty, new BigDecimal(amount)))
                    .as(amount).hasMessageStartingWith("Amount must be");
            assertThatThrownBy(() -> accountService.transferAmount(empty, "bob", new BigDecimal(amount)))
                    .as(amount).hasMessageStartingWith("Amount must be");
            assertThatThrownBy(() -> accountService.deposit(empty, new BigDecimal(amount)))
                    .as(amount).hasMessageStartingWith("Amount must be");
        }
        assertThat(balanceOf("carol")).isEqualByComparingTo("0.00");
        String manyZeros = "1." + "0".repeat(200_000);
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> accountService.deposit(empty, new BigDecimal(manyZeros)));
        assertThatThrownBy(() -> accountService.deposit(empty, new BigDecimal(manyZeros + "1")))
                .hasMessage("Amount must be in whole cents");
        assertThat(balanceOf("carol")).isEqualByComparingTo("1.00");
        assertThat(balanceOf("bob")).isEqualByComparingTo("0.00");
        assertThat(transactionRepository.findByAccountIdOrderByTimestampDesc(empty.getId())).isEmpty();
    }

    @Test
    void rejectsUsernamesLongerThanTheFormerColumnLimit() {
        assertThatThrownBy(() -> accountService.registerAccount("x".repeat(256), "pw"))
                .hasMessageContaining("at most 255");
        assertThat(accountRepository.findByUsername("x".repeat(256))).isEmpty();
        String emoji255 = "\uD83D\uDE00".repeat(255);
        assertThat(accountService.registerAccount(emoji255, "pw").getUsername()).isEqualTo(emoji255);
    }

    @Test
    void failureAfterDebitAndCreditRollsBackTheWholeTransfer() {
        doThrow(new RuntimeException("simulated crash while writing history"))
                .when(transactionRepository)
                .save(argThat((Transaction t) -> t != null && t.getCategory() == TransactionCategory.TRANSFER_IN));

        assertThatThrownBy(() -> accountService.transferAmount(alice, "bob", new BigDecimal("200.00")))
                .hasMessageContaining("simulated crash");

        assertThat(balanceOf("alice")).isEqualByComparingTo("500.00");
        assertThat(balanceOf("bob")).isEqualByComparingTo("0.00");
        assertThat(transactionRepository.findByAccountIdOrderByTimestampDesc(alice.getId()))
                .extracting(Transaction::getCategory).containsExactly(TransactionCategory.DEPOSIT);
        assertThat(transactionRepository.findByAccountIdOrderByTimestampDesc(bob.getId())).isEmpty();
    }

    @Test
    void unknownRecipientLeavesSenderBalanceUntouched() {
        assertThatThrownBy(() -> accountService.transferAmount(alice, "nobody", new BigDecimal("50.00")))
                .hasMessage("Recipient account not found");

        assertThat(balanceOf("alice")).isEqualByComparingTo("500.00");
        assertThat(transactionRepository.findByAccountIdOrderByTimestampDesc(alice.getId())).hasSize(1);
    }

    @Test
    void insufficientFundsRejectsTransferAndWithdrawal() {
        assertThatThrownBy(() -> accountService.transferAmount(alice, "bob", new BigDecimal("500.01")))
                .hasMessage("Insufficient funds");
        assertThatThrownBy(() -> accountService.withdraw(alice, new BigDecimal("600.00")))
                .hasMessage("Insufficient funds");

        assertThat(balanceOf("alice")).isEqualByComparingTo("500.00");
        assertThat(balanceOf("bob")).isEqualByComparingTo("0.00");
    }

    @Test
    void usernamesAreUnique() {
        assertThatThrownBy(() -> accountService.registerAccount("alice", "other"))
                .hasMessage("Username already exists");

        Account duplicate = new Account();
        duplicate.setUsername("bob");
        duplicate.setBalance(BigDecimal.ZERO);
        assertThatThrownBy(() -> accountRepository.insert(duplicate)).isInstanceOf(DuplicateKeyException.class);
    }

    private BigDecimal balanceOf(String username) {
        return accountRepository.findByUsername(username).orElseThrow().getBalance();
    }
}
