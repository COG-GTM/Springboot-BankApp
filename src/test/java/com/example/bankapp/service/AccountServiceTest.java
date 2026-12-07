package com.example.bankapp.service;

import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class AccountServiceTest {

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @BeforeEach
    void cleanDatabase() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
    }

    private Account accountWithBalance(String username, String balance) {
        Account account = accountService.registerAccount(username, "pw");
        account.setBalance(new BigDecimal(balance));
        return accountRepository.save(account);
    }

    private BigDecimal balanceOf(String username) {
        return accountRepository.findByUsername(username).orElseThrow().getBalance();
    }

    @Test
    void hasSufficientFundsIsTrueWhenBalanceEqualsAmount() {
        Account alice = accountWithBalance("alice", "100.00");

        assertThat(accountService.hasSufficientFunds(alice, new BigDecimal("100.00"))).isTrue();
    }

    @Test
    void withdrawingTheExactBalanceEmptiesTheAccount() {
        Account alice = accountWithBalance("alice", "100.00");

        accountService.withdraw(alice, new BigDecimal("100.00"));

        assertThat(balanceOf("alice")).isEqualByComparingTo("0");
    }

    @Test
    void transferringTheExactBalanceMovesAllFunds() {
        Account alice = accountWithBalance("alice", "100.00");
        accountWithBalance("bob", "0.00");

        accountService.transferAmount(alice, "bob", new BigDecimal("100.00"));

        assertThat(balanceOf("alice")).isEqualByComparingTo("0");
        assertThat(balanceOf("bob")).isEqualByComparingTo("100.00");
    }

    @Test
    void transactionHistoryRangeIncludesTransactionsOnTheEndDate() {
        Account alice = accountWithBalance("alice", "0.00");
        LocalDate from = LocalDate.of(2026, 3, 1);
        LocalDate to = LocalDate.of(2026, 3, 31);
        transactionRepository.save(new Transaction(new BigDecimal("10"), "Deposit", from.atTime(9, 0), alice));
        transactionRepository.save(new Transaction(new BigDecimal("20"), "Deposit", to.atTime(15, 30), alice));
        transactionRepository.save(new Transaction(new BigDecimal("30"), "Deposit", to.plusDays(1).atStartOfDay(), alice));

        List<Transaction> history = accountService.getTransactionHistory(alice, from, to);

        assertThat(history).extracting(Transaction::getTimestamp)
                .containsExactly(from.atTime(9, 0), to.atTime(15, 30));
    }

    @Test
    void transactionHistoryRangeAcceptsMaxEndDate() {
        Account alice = accountWithBalance("alice", "0.00");
        LocalDate from = LocalDate.of(2026, 3, 1);
        transactionRepository.save(new Transaction(new BigDecimal("10"), "Deposit", from.atTime(9, 0), alice));

        List<Transaction> history = accountService.getTransactionHistory(alice, from, LocalDate.MAX);

        assertThat(history).extracting(Transaction::getTimestamp).containsExactly(from.atTime(9, 0));
    }

    @Test
    void transferToSelfDoesNotChangeBalance() {
        Account alice = accountWithBalance("alice", "100.00");

        assertThatThrownBy(() -> accountService.transferAmount(alice, "alice", new BigDecimal("40.00")))
                .hasMessage("Cannot transfer to your own account");

        assertThat(balanceOf("alice")).isEqualByComparingTo("100.00");
    }

    @Test
    void transferToSelfWithDifferentlyCasedUsernameIsRejected() {
        Account alice = accountWithBalance("alice", "100.00");

        assertThatThrownBy(() -> accountService.transferAmount(alice, "ALICE", new BigDecimal("40.00")))
                .hasMessage("Cannot transfer to your own account");

        assertThat(balanceOf("alice")).isEqualByComparingTo("100.00");
    }

    @Test
    void loadUserByUsernameThrowsUsernameNotFoundForUnknownUser() {
        assertThatThrownBy(() -> accountService.loadUserByUsername("nobody"))
                .isInstanceOf(UsernameNotFoundException.class);
    }
}
