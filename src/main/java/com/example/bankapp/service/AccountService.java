package com.example.bankapp.service;

import com.example.bankapp.model.Account;
import com.example.bankapp.model.OwnTransferDirection;
import com.example.bankapp.model.SavingsAccount;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.SavingsAccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Service
public class AccountService implements UserDetailsService {

    private static final String SAVINGS_ALREADY_OPEN = "You already have a Savings account";

    private final PasswordEncoder passwordEncoder;
    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final SavingsAccountRepository savingsAccountRepository;

    public AccountService(PasswordEncoder passwordEncoder,
                          AccountRepository accountRepository,
                          TransactionRepository transactionRepository,
                          SavingsAccountRepository savingsAccountRepository) {
        this.passwordEncoder = passwordEncoder;
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.savingsAccountRepository = savingsAccountRepository;
    }

    public Account findAccountByUsername(String username) {
        return accountRepository.findByUsername(username).orElseThrow(() -> new RuntimeException("Account not found"));
    }

    public Account registerAccount(String username, String password) {
        if (accountRepository.findByUsername(username).isPresent()) {
            throw new RuntimeException("Username already exists");
        }

        Account account = new Account();
        account.setUsername(username);
        account.setPassword(passwordEncoder.encode(password)); // Encrypt password
        account.setBalance(BigDecimal.ZERO); // Initial balance set to 0
        return accountRepository.save(account);
    }


    public void deposit(Account account, BigDecimal amount) {
        account.setBalance(account.getBalance().add(amount));
        accountRepository.save(account);

        Transaction transaction = new Transaction(
                amount,
                "Deposit",
                LocalDateTime.now(),
                account
        );
        transactionRepository.save(transaction);
    }

    public void withdraw(Account account, BigDecimal amount) {
        if (account.getBalance().compareTo(amount) < 0) {
            throw new RuntimeException("Insufficient funds");
        }
        account.setBalance(account.getBalance().subtract(amount));
        accountRepository.save(account);

        Transaction transaction = new Transaction(
                amount,
                "Withdrawal",
                LocalDateTime.now(),
                account
        );
        transactionRepository.save(transaction);
    }

    public List<Transaction> getTransactionHistory(Account account) {
        return transactionRepository.findByAccountId(account.getId());
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {

        Account account = findAccountByUsername(username);
        if (account == null) {
            throw new UsernameNotFoundException("Username or Password not found");
        }
        return new Account(
                account.getUsername(),
                account.getPassword(),
                account.getBalance(),
                account.getTransactions(),
                authorities());
    }

    public Collection<? extends GrantedAuthority> authorities() {
        return Arrays.asList(new SimpleGrantedAuthority("USER"));
    }

    public void transferAmount(Account fromAccount, String toUsername, BigDecimal amount) {
        if (fromAccount.getBalance().compareTo(amount) < 0) {
            throw new RuntimeException("Insufficient funds");
        }

        Account toAccount = accountRepository.findByUsername(toUsername)
                .orElseThrow(() -> new RuntimeException("Recipient account not found"));

        // Deduct from sender's account
        fromAccount.setBalance(fromAccount.getBalance().subtract(amount));
        accountRepository.save(fromAccount);

        // Add to recipient's account
        toAccount.setBalance(toAccount.getBalance().add(amount));
        accountRepository.save(toAccount);

        // Create transaction records for both accounts
        Transaction debitTransaction = new Transaction(
                amount,
                "Transfer Out to " + toAccount.getUsername(),
                LocalDateTime.now(),
                fromAccount
        );
        transactionRepository.save(debitTransaction);

        Transaction creditTransaction = new Transaction(
                amount,
                "Transfer In from " + fromAccount.getUsername(),
                LocalDateTime.now(),
                toAccount
        );
        transactionRepository.save(creditTransaction);
    }

    public Optional<SavingsAccount> findSavingsAccount(Account owner) {
        return savingsAccountRepository.findByOwnerId(owner.getId());
    }

    public SavingsAccount openSavingsAccount(Account owner) {
        if (findSavingsAccount(owner).isPresent()) {
            throw new IllegalStateException(SAVINGS_ALREADY_OPEN);
        }
        try {
            return savingsAccountRepository.save(new SavingsAccount(owner));
        } catch (DataIntegrityViolationException e) {
            throw new IllegalStateException(SAVINGS_ALREADY_OPEN, e);
        }
    }

    @Transactional
    public void transferBetweenOwnAccounts(Account owner, OwnTransferDirection direction, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Amount can have at most two decimal places");
        }
        SavingsAccount savings = findSavingsAccount(owner)
                .orElseThrow(() -> new IllegalStateException("Open a Savings account first"));

        boolean toSavings = direction == OwnTransferDirection.CHECKING_TO_SAVINGS;
        BigDecimal sourceBalance = toSavings ? owner.getBalance() : savings.getBalance();
        if (sourceBalance.compareTo(amount) < 0) {
            throw new IllegalArgumentException("Insufficient funds");
        }

        if (toSavings) {
            owner.setBalance(owner.getBalance().subtract(amount));
            savings.setBalance(savings.getBalance().add(amount));
        } else {
            savings.setBalance(savings.getBalance().subtract(amount));
            owner.setBalance(owner.getBalance().add(amount));
        }
        accountRepository.save(owner);
        savingsAccountRepository.save(savings);

        transactionRepository.save(new Transaction(
                amount,
                toSavings ? "Transfer Out to Savings" : "Transfer In from Savings",
                LocalDateTime.now(ZoneId.systemDefault()),
                owner
        ));
    }

}
