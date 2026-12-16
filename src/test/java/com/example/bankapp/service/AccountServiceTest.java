package com.example.bankapp.service;

import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private AccountService accountService;

    private Account sender;
    private Account recipient;

    @BeforeEach
    void setUp() {
        sender = account(1L, "alice", "100.00");
        recipient = account(2L, "bob", "50.00");
    }

    @Test
    void transferAmountMovesFundsAndRecordsBothTransactions() {
        when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(recipient));
        Map<String, BigDecimal> balancesAtSave = recordBalancesAtSave();

        accountService.transferAmount(sender, "bob", new BigDecimal("30.00"));

        assertThat(sender.getBalance()).isEqualByComparingTo("70.00");
        assertThat(recipient.getBalance()).isEqualByComparingTo("80.00");
        assertThat(balancesAtSave.get("alice")).isEqualByComparingTo("70.00");
        assertThat(balancesAtSave.get("bob")).isEqualByComparingTo("80.00");

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository, times(2)).save(captor.capture());
        List<Transaction> saved = captor.getAllValues();

        Transaction debit = saved.stream().filter(t -> t.getAccount() == sender).findFirst().orElseThrow();
        assertThat(debit.getType()).isEqualTo("Transfer Out to bob");
        assertThat(debit.getAmount()).isEqualByComparingTo("30.00");
        assertThat(debit.getAccount()).isSameAs(sender);
        assertThat(debit.getTimestamp()).isNotNull();

        Transaction credit = saved.stream().filter(t -> t.getAccount() == recipient).findFirst().orElseThrow();
        assertThat(credit.getType()).isEqualTo("Transfer In from alice");
        assertThat(credit.getAmount()).isEqualByComparingTo("30.00");
        assertThat(credit.getAccount()).isSameAs(recipient);
        assertThat(credit.getTimestamp()).isNotNull();
    }

    @Test
    void transferAmountOfFullBalanceSucceedsAndLeavesZero() {
        when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(recipient));
        Map<String, BigDecimal> balancesAtSave = recordBalancesAtSave();

        accountService.transferAmount(sender, "bob", new BigDecimal("100.00"));

        assertThat(sender.getBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(recipient.getBalance()).isEqualByComparingTo("150.00");
        assertThat(balancesAtSave.get("alice")).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(balancesAtSave.get("bob")).isEqualByComparingTo("150.00");
        verify(transactionRepository, times(2)).save(any(Transaction.class));
    }

    @Test
    void transferAmountWithInsufficientFundsThrowsAndChangesNothing() {
        BigDecimal amount = new BigDecimal("100.01");

        assertThatThrownBy(() -> accountService.transferAmount(sender, "bob", amount))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Insufficient funds");

        assertThat(sender.getBalance()).isEqualByComparingTo("100.00");
        assertThat(recipient.getBalance()).isEqualByComparingTo("50.00");
        verify(accountRepository, never()).findByUsername(anyString());
        verify(accountRepository, never()).save(any(Account.class));
        verify(transactionRepository, never()).save(any(Transaction.class));
    }

    @Test
    void transferAmountToUnknownRecipientThrowsAndChangesNothing() {
        when(accountRepository.findByUsername("nobody")).thenReturn(Optional.empty());
        BigDecimal amount = new BigDecimal("10.00");

        assertThatThrownBy(() -> accountService.transferAmount(sender, "nobody", amount))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Recipient account not found");

        assertThat(sender.getBalance()).isEqualByComparingTo("100.00");
        verify(accountRepository, never()).save(any(Account.class));
        verify(transactionRepository, never()).save(any(Transaction.class));
    }

    private Map<String, BigDecimal> recordBalancesAtSave() {
        Map<String, BigDecimal> balances = new HashMap<>();
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> {
            Account saved = invocation.getArgument(0);
            balances.put(saved.getUsername(), saved.getBalance());
            return saved;
        });
        return balances;
    }

    private static Account account(Long id, String username, String balance) {
        Account account = new Account();
        account.setId(id);
        account.setUsername(username);
        account.setBalance(new BigDecimal(balance));
        return account;
    }
}
