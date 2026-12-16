package com.example.bankapp.repository;

import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@ActiveProfiles("test")
class TransactionRepositoryTest {

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Test
    void findByAccountIdReturnsNewestFirstWithIdTieBreak() {
        Account account = saveAccount("alice");
        Account other = saveAccount("bob");
        LocalDateTime base = LocalDateTime.of(2026, 1, 1, 9, 0);

        Transaction middle = save(account, "Deposit", base.plusHours(1));
        Transaction oldest = save(account, "Withdrawal", base);
        Transaction newest = save(account, "Deposit", base.plusHours(2));
        Transaction sameTimeAsNewest = save(account, "Transfer Out to bob", base.plusHours(2));
        save(other, "Deposit", base.plusHours(3));

        List<Transaction> history = transactionRepository.findByAccountIdOrderByTimestampDescIdDesc(account.getId());

        assertThat(history).extracting(Transaction::getId).containsExactly(
                sameTimeAsNewest.getId(), newest.getId(), middle.getId(), oldest.getId());
    }

    private Account saveAccount(String username) {
        Account account = new Account();
        account.setUsername(username);
        account.setPassword("not-a-real-password");
        account.setBalance(BigDecimal.ZERO);
        return accountRepository.save(account);
    }

    private Transaction save(Account account, String type, LocalDateTime timestamp) {
        return transactionRepository.save(new Transaction(BigDecimal.TEN, type, timestamp, account));
    }
}
