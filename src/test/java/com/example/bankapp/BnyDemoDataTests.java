package com.example.bankapp;

import com.example.bankapp.config.BnyDemoData;
import com.example.bankapp.model.Account;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import java.math.BigDecimal;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles({"test", "demo"})
class BnyDemoDataTests {
    private static final String PASSWORD = UUID.randomUUID().toString();
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bny.demo.password", () -> PASSWORD);
        registry.add("bny.demo.reset", () -> false);
    }
    @Autowired BnyDemoData seed;
    @Autowired AccountRepository accounts;
    @Autowired TransactionRepository transactions;
    @Autowired PasswordEncoder encoder;

    @Test
    void seedsReconciledAccountsPreservesActivityAndOnlyResetsNamedFixtures() {
        Account treasury = accounts.findByUsername("bny.treasury").orElseThrow();
        assertThat(treasury.getBalance()).isEqualByComparingTo("12845000.00");
        assertThat(encoder.matches(PASSWORD, treasury.getPassword())).isTrue();
        assertThat(transactions.count()).isEqualTo(8);
        for (Account account : accounts.findAll()) {
            BigDecimal ledger = transactions.findByAccountId(account.getId()).stream()
                .map(t -> t.getType().equals("Deposit") || t.getType().startsWith("Transfer In")
                    ? t.getAmount() : t.getAmount().negate())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(ledger).isEqualByComparingTo(account.getBalance());
        }
        treasury.setBalance(new BigDecimal("42.00"));
        accounts.save(treasury);
        seed.run();
        assertThat(accounts.findById(treasury.getId()).orElseThrow().getBalance()).isEqualByComparingTo("42.00");
        Account other = new Account("unrelated-fixture", encoder.encode(UUID.randomUUID().toString()), BigDecimal.TEN, null, null);
        accounts.save(other);
        new BnyDemoData(accounts, transactions, encoder, PASSWORD, true).run();
        assertThat(accounts.count()).isEqualTo(4);
        assertThat(transactions.count()).isEqualTo(8);
        assertThat(accounts.findById(other.getId()).orElseThrow().getBalance()).isEqualByComparingTo(BigDecimal.TEN);
        assertThat(accounts.findById(treasury.getId()).orElseThrow().getBalance()).isEqualByComparingTo("12845000.00");
        assertThatThrownBy(() -> new BnyDemoData(accounts, transactions, encoder, "", true).run())
            .isInstanceOf(IllegalArgumentException.class);
    }
}
