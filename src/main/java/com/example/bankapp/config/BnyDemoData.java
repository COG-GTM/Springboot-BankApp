package com.example.bankapp.config;

import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

/** Synthetic, opt-in fixtures. Never enable the demo profile against a production database. */
@Component
@Profile("demo")
public class BnyDemoData implements CommandLineRunner {
    private final AccountRepository accounts;
    private final TransactionRepository transactions;
    private final PasswordEncoder encoder;
    private final String password;
    private final boolean reset;

    public BnyDemoData(AccountRepository accounts, TransactionRepository transactions,
                       PasswordEncoder encoder,
                       @Value("${bny.demo.password:}") String password,
                       @Value("${bny.demo.reset:false}") boolean reset) {
        this.accounts = accounts;
        this.transactions = transactions;
        this.encoder = encoder;
        this.password = password;
        this.reset = reset;
    }

    @Override
    @Transactional
    public void run(String... args) {
        List<String> names = Arrays.asList("bny.treasury", "bny.settlement", "bny.liquidity");
        long existing = names.stream().filter(name -> accounts.findByUsername(name).isPresent()).count();
        if (!reset && existing == names.size()) {
            return; // Preserve activity and passwords on ordinary demo restarts.
        }
        if (!reset && existing > 0) {
            throw new IllegalStateException("Partial BNY fixtures found. Use a disposable database or explicitly enable bny.demo.reset.");
        }
        if (password.length() < 12) {
            throw new IllegalArgumentException("Set BNY_DEMO_PASSWORD to at least 12 characters before creating or resetting demo accounts.");
        }
        LocalDate day = LocalDate.now();
        String hash = encoder.encode(password);
        for (int i = 0; i < names.size(); i++) {
            Account account = accounts.findByUsername(names.get(i)).orElseGet(Account::new);
            if (account.getId() != null) {
                transactions.deleteAll(transactions.findByAccountId(account.getId()));
                transactions.flush();
            }
            account.setUsername(names.get(i));
            account.setPassword(hash);
            account.setBalance(new BigDecimal(i == 0 ? "12845000.00" : i == 1 ? "4250000.00" : "8750000.00"));
            accounts.saveAndFlush(account);
            if (i == 0) {
                transactions.save(new Transaction(new BigDecimal("15000000.00"), "Deposit", day.minusDays(5).atTime(9, 0), account));
                transactions.save(new Transaction(new BigDecimal("750000.00"), "Withdrawal", day.minusDays(3).atTime(14, 30), account));
                transactions.save(new Transaction(new BigDecimal("1250000.00"), "Transfer Out to bny.settlement", day.minusDays(2).atTime(10, 15), account));
                transactions.save(new Transaction(new BigDecimal("155000.00"), "Withdrawal", day.minusDays(1).atTime(11, 45), account));
            } else if (i == 1) {
                transactions.save(new Transaction(new BigDecimal("3000000.00"), "Deposit", day.minusDays(5).atTime(9, 30), account));
                transactions.save(new Transaction(new BigDecimal("1250000.00"), "Transfer In from bny.treasury", day.minusDays(2).atTime(10, 15), account));
            } else {
                transactions.save(new Transaction(new BigDecimal("9000000.00"), "Deposit", day.minusDays(5).atTime(10, 0), account));
                transactions.save(new Transaction(new BigDecimal("250000.00"), "Withdrawal", day.minusDays(1).atTime(15, 0), account));
            }
        }
    }
}
