package com.example.bankapp.service;

import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.model.TransactionCategory;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.bson.types.Decimal128;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

@Service
public class AccountService implements UserDetailsService {

    private static final int MAX_AMOUNT_DIGITS = 12;
    private static final int MAX_USERNAME_LENGTH = 255;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private MongoTemplate mongoTemplate;

    public Account findAccountByUsername(String username) {
        return accountRepository.findByUsername(username).orElseThrow(() -> new RuntimeException("Account not found"));
    }

    public Account registerAccount(String username, String password) {
        if (username.length() > MAX_USERNAME_LENGTH) {
            throw new RuntimeException("Username must be at most " + MAX_USERNAME_LENGTH + " characters");
        }
        if (accountRepository.findByUsername(username).isPresent()) {
            throw new RuntimeException("Username already exists");
        }

        Account account = new Account();
        account.setUsername(username);
        account.setPassword(passwordEncoder.encode(password)); // Encrypt password
        account.setBalance(BigDecimal.ZERO.setScale(2)); // Initial balance set to 0
        try {
            return accountRepository.insert(account);
        } catch (DuplicateKeyException e) {
            throw new RuntimeException("Username already exists");
        }
    }

    @Transactional
    public void deposit(Account account, BigDecimal amount) {
        BigDecimal value = toMoney(amount);
        adjustBalance(account.getUsername(), value, null);
        transactionRepository.save(new Transaction(
                value, "Deposit", LocalDateTime.now(), account.getId(), TransactionCategory.DEPOSIT, null));
        account.setBalance(account.getBalance().add(value));
    }

    @Transactional
    public void withdraw(Account account, BigDecimal amount) {
        BigDecimal value = toMoney(amount);
        if (!adjustBalance(account.getUsername(), value.negate(), value)) {
            throw new RuntimeException("Insufficient funds");
        }
        transactionRepository.save(new Transaction(
                value, "Withdrawal", LocalDateTime.now(), account.getId(), TransactionCategory.WITHDRAWAL, null));
        account.setBalance(account.getBalance().subtract(value));
    }

    public List<Transaction> getTransactionHistory(Account account) {
        return transactionRepository.findByAccountIdOrderByTimestampDescIdDesc(account.getId());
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
                authorities());
    }

    public Collection<? extends GrantedAuthority> authorities() {
        return Arrays.asList(new SimpleGrantedAuthority("USER"));
    }

    /**
     * Moves money between two accounts in one MongoDB multi-document transaction: both balance
     * updates and both history entries commit together, or none of them do.
     */
    @Transactional
    public void transferAmount(Account fromAccount, String toUsername, BigDecimal amount) {
        if (fromAccount.getUsername().equals(toUsername)) {
            throw new RuntimeException("Cannot transfer to your own account");
        }
        BigDecimal value = toMoney(amount);
        if (!adjustBalance(fromAccount.getUsername(), value.negate(), value)) {
            throw new RuntimeException("Insufficient funds");
        }

        Account toAccount = accountRepository.findByUsername(toUsername)
                .orElseThrow(() -> new RuntimeException("Recipient account not found"));
        adjustBalance(toAccount.getUsername(), value, null);

        LocalDateTime now = LocalDateTime.now();
        transactionRepository.save(new Transaction(
                value, "Transfer Out to " + toAccount.getUsername(), now,
                fromAccount.getId(), TransactionCategory.TRANSFER_OUT, toAccount.getUsername()));
        transactionRepository.save(new Transaction(
                value, "Transfer In from " + fromAccount.getUsername(), now,
                toAccount.getId(), TransactionCategory.TRANSFER_IN, fromAccount.getUsername()));

        fromAccount.setBalance(fromAccount.getBalance().subtract(value));
    }

    private BigDecimal toMoney(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new RuntimeException("Amount must be greater than zero");
        }
        if (amount.precision() - amount.scale() > MAX_AMOUNT_DIGITS) {
            throw new RuntimeException("Amount is too large");
        }
        BigDecimal value = amount.setScale(2, RoundingMode.HALF_UP);
        if (value.signum() <= 0) {
            throw new RuntimeException("Amount must be at least $0.01");
        }
        return value;
    }

    /**
     * Atomically adds {@code delta} to the account balance. When {@code requiredBalance} is set the
     * update only applies if the current balance is at least that much, which guards against
     * concurrent overdrafts. Returns whether the balance was changed.
     */
    private boolean adjustBalance(String username, BigDecimal delta, BigDecimal requiredBalance) {
        Query query = Query.query(Criteria.where("username").is(username));
        if (requiredBalance != null) {
            query.addCriteria(Criteria.where("balance").gte(new Decimal128(requiredBalance)));
        }
        Update update = new Update().inc("balance", new Decimal128(delta));
        return mongoTemplate.updateFirst(query, update, Account.class).getModifiedCount() == 1;
    }

}
