package com.example.bankapp.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.bankapp.model.Account;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTransferLoggingTest {

    private static final BigDecimal TEN = new BigDecimal("10.00");

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @InjectMocks
    private AccountService accountService;

    private final Logger serviceLogger = (Logger) LoggerFactory.getLogger(AccountService.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    private Account alice;

    @BeforeEach
    void setUp() {
        appender.start();
        serviceLogger.addAppender(appender);
        alice = account(1L, "alice", "100.00");
    }

    @AfterEach
    void tearDown() {
        serviceLogger.detachAppender(appender);
    }

    @Test
    void successfulTransferLogsOneSuccessLine() {
        when(accountRepository.findByUsername("bob")).thenReturn(Optional.of(account(2L, "bob", "0.00")));

        accountService.transferAmount(alice, "bob", new BigDecimal("25.00"));

        assertSingleInfoLine("Transfer attempt: sender=alice recipient=bob amount=25.00 outcome=SUCCESS");
    }

    @Test
    void insufficientFundsLogsOneLineAndKeepsCustomerError() {
        BigDecimal amount = new BigDecimal("500.00");

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> accountService.transferAmount(alice, "bob", amount));

        assertEquals("Insufficient funds", ex.getMessage());
        assertSingleInfoLine("Transfer attempt: sender=alice recipient=bob amount=500.00 outcome=INSUFFICIENT_FUNDS");
    }

    @Test
    void unknownRecipientLogsOneLineWithRecipientAsEnteredAndKeepsCustomerError() {
        when(accountRepository.findByUsername(" Nobody ")).thenReturn(Optional.empty());

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> accountService.transferAmount(alice, " Nobody ", TEN));

        assertEquals("Recipient account not found", ex.getMessage());
        assertSingleInfoLine("Transfer attempt: sender=alice recipient= Nobody  amount=10.00 outcome=RECIPIENT_NOT_FOUND");
    }

    @Test
    void lineBreaksInRecipientCannotForgeExtraLogLines() {
        String forged = "bob\nTransfer attempt: sender=eve\r";
        when(accountRepository.findByUsername(forged)).thenReturn(Optional.empty());

        assertThrows(RuntimeException.class,
                () -> accountService.transferAmount(alice, forged, TEN));

        assertSingleInfoLine("Transfer attempt: sender=alice recipient=bob_Transfer attempt: sender=eve_ amount=10.00 outcome=RECIPIENT_NOT_FOUND");
    }

    @Test
    void terminalControlCharactersInRecipientAreNotLogged() {
        String withEscapes = "bob\u001b[2J\u009b31m";
        when(accountRepository.findByUsername(withEscapes)).thenReturn(Optional.empty());

        assertThrows(RuntimeException.class,
                () -> accountService.transferAmount(alice, withEscapes, TEN));

        assertSingleInfoLine("Transfer attempt: sender=alice recipient=bob_[2J_31m amount=10.00 outcome=RECIPIENT_NOT_FOUND");
    }

    @Test
    void lineBreaksInSenderCannotForgeExtraLogLines() {
        Account mallory = account(3L, "mallory\r\nTransfer attempt: sender=eve", "0.00");

        assertThrows(RuntimeException.class,
                () -> accountService.transferAmount(mallory, "bob", TEN));

        assertSingleInfoLine("Transfer attempt: sender=mallory__Transfer attempt: sender=eve recipient=bob amount=10.00 outcome=INSUFFICIENT_FUNDS");
    }

    private void assertSingleInfoLine(String expected) {
        List<ILoggingEvent> events = appender.list;
        assertEquals(1, events.size());
        assertEquals(Level.INFO, events.get(0).getLevel());
        assertEquals(expected, events.get(0).getFormattedMessage());
    }

    private static Account account(Long id, String username, String balance) {
        Account account = new Account();
        account.setId(id);
        account.setUsername(username);
        account.setBalance(new BigDecimal(balance));
        return account;
    }
}
