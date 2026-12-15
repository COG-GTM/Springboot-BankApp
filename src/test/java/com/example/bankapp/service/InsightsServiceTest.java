package com.example.bankapp.service;

import com.example.bankapp.MongoIntegrationTest;
import com.example.bankapp.dto.InsightsSummary;
import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.model.TransactionCategory;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class InsightsServiceTest extends MongoIntegrationTest {

    @Autowired
    private InsightsService insightsService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private Account alice;
    private Account bob;
    private final YearMonth now = YearMonth.now();

    @BeforeEach
    void setUp() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        alice = accountRepository.save(new Account("alice", "x", new BigDecimal("500.00"), null));
        bob = accountRepository.save(new Account("bob", "x", new BigDecimal("100.00"), null));
    }

    @Test
    void summarisesTotalsMonthlyFlowAndCounterpartiesForOneUser() {
        record(alice, "1000.00", TransactionCategory.DEPOSIT, null, 3);
        record(alice, "300.00", TransactionCategory.WITHDRAWAL, null, 2);
        record(alice, "200.00", TransactionCategory.TRANSFER_OUT, "bob", 1);
        record(alice, "50.00", TransactionCategory.TRANSFER_IN, "carol", 0);
        record(alice, "25.00", TransactionCategory.TRANSFER_IN, "carol", 0);
        record(alice, "999.00", TransactionCategory.DEPOSIT, null, 8);
        record(bob, "200.00", TransactionCategory.TRANSFER_IN, "alice", 1);
        record(bob, "100.00", TransactionCategory.WITHDRAWAL, null, 1);

        InsightsSummary summary = insightsService.summaryFor(alice);

        assertThat(summary.username).isEqualTo("alice");
        assertThat(summary.balance).isEqualTo("500.00");
        assertThat(summary.dataStore).isEqualTo("MongoDB");
        assertThat(summary.totals.deposits).isEqualTo("1999.00");
        assertThat(summary.totals.withdrawals).isEqualTo("300.00");
        assertThat(summary.totals.transfersIn).isEqualTo("75.00");
        assertThat(summary.totals.transfersOut).isEqualTo("200.00");

        assertThat(summary.monthly).extracting(m -> m.month, m -> m.moneyIn.toPlainString(), m -> m.moneyOut.toPlainString())
                .containsExactly(
                        tuple(now.minusMonths(5).toString(), "0.00", "0.00"),
                        tuple(now.minusMonths(4).toString(), "0.00", "0.00"),
                        tuple(now.minusMonths(3).toString(), "1000.00", "0.00"),
                        tuple(now.minusMonths(2).toString(), "0.00", "300.00"),
                        tuple(now.minusMonths(1).toString(), "0.00", "200.00"),
                        tuple(now.toString(), "75.00", "0.00"));

        assertThat(summary.topCounterparties).extracting(c -> c.username, c -> c.direction, c -> c.total.toPlainString(), c -> c.count)
                .containsExactly(
                        tuple("bob", "OUT", "200.00", 1L),
                        tuple("carol", "IN", "75.00", 2L));
    }

    @Test
    void returnsZerosForAnAccountWithoutTransactions() {
        InsightsSummary summary = insightsService.summaryFor(bob);

        assertThat(summary.totals.deposits).isEqualTo("0.00");
        assertThat(summary.totals.transfersOut).isEqualTo("0.00");
        assertThat(summary.monthly).hasSize(6);
        assertThat(summary.monthly).allSatisfy(m -> {
            assertThat(m.moneyIn.toPlainString()).isEqualTo("0.00");
            assertThat(m.moneyOut.toPlainString()).isEqualTo("0.00");
        });
        assertThat(summary.topCounterparties).isEmpty();
    }

    @Test
    void keepsOnlyTheTopFiveCounterpartiesByTotal() {
        for (int i = 1; i <= 7; i++) {
            record(alice, i + "0.00", TransactionCategory.TRANSFER_OUT, "user" + i, 0);
        }

        InsightsSummary summary = insightsService.summaryFor(alice);

        assertThat(summary.topCounterparties).extracting(c -> c.username)
                .containsExactly("user7", "user6", "user5", "user4", "user3");
    }

    private void record(Account account, String amount, TransactionCategory category, String counterparty, int monthsAgo) {
        LocalDateTime when = now.minusMonths(monthsAgo).atDay(10).atTime(12, 0);
        transactionRepository.save(new Transaction(
                new BigDecimal(amount), category.name(), when, account.getId(), category, counterparty));
    }
}
