package com.example.bankapp.service;

import com.example.bankapp.model.Account;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class AccountServiceAmountValidationTest {

    private static final BigDecimal STARTING_BALANCE = new BigDecimal("100.00");

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @InjectMocks
    private AccountService accountService;

    private Account account;

    @BeforeEach
    void setUp() {
        account = new Account();
        account.setId(1L);
        account.setUsername("alice");
        account.setBalance(STARTING_BALANCE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.00", "-0.01", "-50"})
    void depositRejectsNonPositiveAmount(String amount) {
        BigDecimal value = new BigDecimal(amount);

        assertThatThrownBy(() -> accountService.deposit(account, value))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Amount must be greater than zero");

        assertThat(account.getBalance()).isEqualByComparingTo(STARTING_BALANCE);
        verifyNoInteractions(accountRepository, transactionRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.00", "-0.01", "-50"})
    void withdrawRejectsNonPositiveAmount(String amount) {
        BigDecimal value = new BigDecimal(amount);

        assertThatThrownBy(() -> accountService.withdraw(account, value))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Amount must be greater than zero");

        assertThat(account.getBalance()).isEqualByComparingTo(STARTING_BALANCE);
        verifyNoInteractions(accountRepository, transactionRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.00", "-0.01", "-50"})
    void transferRejectsNonPositiveAmount(String amount) {
        BigDecimal value = new BigDecimal(amount);

        assertThatThrownBy(() -> accountService.transferAmount(account, "bob", value))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Amount must be greater than zero");

        assertThat(account.getBalance()).isEqualByComparingTo(STARTING_BALANCE);
        verifyNoInteractions(accountRepository, transactionRepository);
    }

    @Test
    void nullAmountIsRejected() {
        assertThatThrownBy(() -> accountService.deposit(account, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Amount must be greater than zero");

        verifyNoInteractions(accountRepository, transactionRepository);
    }

    @Test
    void depositAcceptsPositiveAmount() {
        accountService.deposit(account, new BigDecimal("25.50"));

        assertThat(account.getBalance()).isEqualByComparingTo("125.50");
        verify(accountRepository).save(account);
        verify(transactionRepository).save(any());
    }

    @Test
    void withdrawAcceptsPositiveAmount() {
        accountService.withdraw(account, new BigDecimal("40"));

        assertThat(account.getBalance()).isEqualByComparingTo("60.00");
        verify(accountRepository).save(account);
        verify(transactionRepository).save(any());
    }

    @Test
    void withdrawStillRejectsInsufficientFunds() {
        BigDecimal tooMuch = new BigDecimal("500");

        assertThatThrownBy(() -> accountService.withdraw(account, tooMuch))
                .hasMessage("Insufficient funds");

        verify(accountRepository, never()).save(any());
    }
}
