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

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class InsightsServiceTest extends MongoContainerTestBase {

    @Autowired
    private InsightsService insightsService;

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private Account alice;

    @BeforeEach
    void setUp() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        alice = accountService.registerAccount("alice", "pw");
        accountService.registerAccount("bob", "pw");
        accountService.registerAccount("carol", "pw");
    }

    @Test
    void newUserGetsZeroTotalsAndSixEmptyMonths() {
        Map<String, Object> summary = insightsService.summaryFor("alice");

        assertThat(summary).containsEntry("username", "alice").containsEntry("dataStore", "MongoDB");
        assertThat(summary.get("balance")).isEqualTo(new BigDecimal("0.00"));
        assertThat(totals(summary)).containsOnly(
                Map.entry("deposits", new BigDecimal("0.00")),
                Map.entry("withdrawals", new BigDecimal("0.00")),
                Map.entry("transfersIn", new BigDecimal("0.00")),
                Map.entry("transfersOut", new BigDecimal("0.00")));
        assertThat(monthly(summary)).hasSize(6).allSatisfy(m -> {
            assertThat(m.get("moneyIn")).isEqualTo(new BigDecimal("0.00"));
            assertThat(m.get("moneyOut")).isEqualTo(new BigDecimal("0.00"));
        });
        assertThat(topCounterparties(summary)).isEmpty();
    }

    @Test
    void worksWhenTheJvmTimezoneIsAFixedOffset() {
        accountService.deposit(alice, new BigDecimal("10.00"));
        TimeZone original = TimeZone.getDefault();
        try {
            for (String id : List.of("GMT+05:30", "GMT", "UTC")) {
                TimeZone.setDefault(TimeZone.getTimeZone(id));
                Map<String, Object> summary = insightsService.summaryFor("alice");
                assertThat(monthly(summary)).as(id).hasSize(6);
                assertThat(totals(summary)).as(id).containsEntry("deposits", new BigDecimal("10.00"));
            }
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @Test
    void aggregatesTotalsMonthlyAndCounterpartiesForTheSignedInUserOnly() {
        accountService.deposit(alice, new BigDecimal("1000.00"));
        accountService.withdraw(alice, new BigDecimal("300.00"));
        accountService.transferAmount(alice, "bob", new BigDecimal("200.00"));
        accountService.transferAmount(alice, "bob", new BigDecimal("50.50"));
        accountService.transferAmount(alice, "carol", new BigDecimal("75.25"));
        accountService.transferAmount(accountService.findAccountByUsername("bob"), "alice", new BigDecimal("20.00"));

        LocalDateTime threeMonthsAgo = LocalDateTime.now().minusMonths(3);
        save(alice, "400.00", TransactionCategory.DEPOSIT, null, threeMonthsAgo);
        save(alice, "120.00", TransactionCategory.WITHDRAWAL, null, threeMonthsAgo);
        // Older than the 6-month window: counts in totals, not in monthly.
        save(alice, "999.00", TransactionCategory.DEPOSIT, null, LocalDateTime.now().minusMonths(8));

        Map<String, Object> summary = insightsService.summaryFor("alice");

        assertThat(summary.get("balance")).isEqualTo(new BigDecimal("394.25"));
        assertThat(totals(summary)).containsOnly(
                Map.entry("deposits", new BigDecimal("2399.00")),
                Map.entry("withdrawals", new BigDecimal("420.00")),
                Map.entry("transfersIn", new BigDecimal("20.00")),
                Map.entry("transfersOut", new BigDecimal("325.75")));

        List<Map<String, Object>> monthly = monthly(summary);
        YearMonth now = YearMonth.now();
        assertThat(monthly).extracting(m -> m.get("month")).containsExactly(
                now.minusMonths(5).toString(), now.minusMonths(4).toString(), now.minusMonths(3).toString(),
                now.minusMonths(2).toString(), now.minusMonths(1).toString(), now.toString());
        assertThat(monthly.get(5)).containsEntry("moneyIn", new BigDecimal("1020.00"))
                .containsEntry("moneyOut", new BigDecimal("625.75"));
        assertThat(monthly.get(2)).containsEntry("moneyIn", new BigDecimal("400.00"))
                .containsEntry("moneyOut", new BigDecimal("120.00"));
        assertThat(monthly.get(0)).containsEntry("moneyIn", new BigDecimal("0.00"))
                .containsEntry("moneyOut", new BigDecimal("0.00"));

        List<Map<String, Object>> top = topCounterparties(summary);
        assertThat(top).hasSize(3);
        assertThat(top.get(0)).containsEntry("username", "bob").containsEntry("direction", "OUT")
                .containsEntry("total", new BigDecimal("250.50")).containsEntry("count", 2);
        assertThat(top.get(1)).containsEntry("username", "carol").containsEntry("direction", "OUT")
                .containsEntry("total", new BigDecimal("75.25")).containsEntry("count", 1);
        assertThat(top.get(2)).containsEntry("username", "bob").containsEntry("direction", "IN")
                .containsEntry("total", new BigDecimal("20.00")).containsEntry("count", 1);

        Map<String, Object> bobSummary = insightsService.summaryFor("bob");
        assertThat(totals(bobSummary)).containsEntry("transfersIn", new BigDecimal("250.50"))
                .containsEntry("transfersOut", new BigDecimal("20.00"))
                .containsEntry("deposits", new BigDecimal("0.00"));
    }

    @Test
    void topCounterpartiesAreCappedAtFive() {
        accountService.deposit(alice, new BigDecimal("1000.00"));
        for (int i = 1; i <= 7; i++) {
            accountService.registerAccount("user" + i, "pw");
            accountService.transferAmount(alice, "user" + i, new BigDecimal(i + ".00"));
        }

        List<Map<String, Object>> top = topCounterparties(insightsService.summaryFor("alice"));

        assertThat(top).extracting(m -> m.get("username"))
                .containsExactly("user7", "user6", "user5", "user4", "user3");
    }

    private void save(Account account, String amount, TransactionCategory category, String counterparty,
                      LocalDateTime timestamp) {
        transactionRepository.save(new Transaction(new BigDecimal(amount), category.name(), category,
                counterparty, timestamp, account.getId()));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> totals(Map<String, Object> summary) {
        return (Map<String, Object>) summary.get("totals");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> monthly(Map<String, Object> summary) {
        return (List<Map<String, Object>>) summary.get("monthly");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> topCounterparties(Map<String, Object> summary) {
        return (List<Map<String, Object>>) summary.get("topCounterparties");
    }
}
