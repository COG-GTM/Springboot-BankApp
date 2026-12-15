package com.example.bankapp.service;

import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import com.example.bankapp.model.TransactionCategory;
import com.example.bankapp.repository.AccountRepository;
import com.example.bankapp.repository.TransactionRepository;
import org.bson.types.Decimal128;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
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

    // Matches the VARCHAR(255) column the MySQL schema enforced.
    private static final int MAX_USERNAME_LENGTH = 255;
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000.00");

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
        if (username.codePointCount(0, username.length()) > MAX_USERNAME_LENGTH) {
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
        amount = validAmount(amount);
        adjustBalance(account, amount);
        transactionRepository.save(new Transaction(
                amount,
                "Deposit",
                TransactionCategory.DEPOSIT,
                null,
                LocalDateTime.now(),
                account.getId()
        ));
    }

    @Transactional
    public void withdraw(Account account, BigDecimal amount) {
        amount = validAmount(amount);
        adjustBalance(account, amount.negate());
        transactionRepository.save(new Transaction(
                amount,
                "Withdrawal",
                TransactionCategory.WITHDRAWAL,
                null,
                LocalDateTime.now(),
                account.getId()
        ));
    }

    public List<Transaction> getTransactionHistory(Account account) {
        return transactionRepository.findByAccountIdOrderByTimestampDesc(account.getId());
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
     * Debit, credit and both history records commit together or not at all
     * (multi-document transaction via MongoTransactionManager).
     */
    @Transactional
    public void transferAmount(Account fromAccount, String toUsername, BigDecimal amount) {
        amount = validAmount(amount);
        adjustBalance(fromAccount, amount.negate());

        Account toAccount = accountRepository.findByUsername(toUsername)
                .orElseThrow(() -> new RuntimeException("Recipient account not found"));
        adjustBalance(toAccount, amount);

        LocalDateTime now = LocalDateTime.now();
        transactionRepository.save(new Transaction(
                amount,
                "Transfer Out to " + toAccount.getUsername(),
                TransactionCategory.TRANSFER_OUT,
                toAccount.getUsername(),
                now,
                fromAccount.getId()
        ));
        transactionRepository.save(new Transaction(
                amount,
                "Transfer In from " + fromAccount.getUsername(),
                TransactionCategory.TRANSFER_IN,
                fromAccount.getUsername(),
                now,
                toAccount.getId()
        ));
    }

    /**
     * Rejects amounts that are not positive whole cents up to {@link #MAX_AMOUNT}, before any
     * rescaling, so sub-cent values cannot round to zero and huge exponents are never expanded.
     */
    private static BigDecimal validAmount(BigDecimal amount) {
        if (amount.signum() <= 0 || amount.compareTo(MAX_AMOUNT) > 0) {
            throw new RuntimeException("Amount must be between 0.01 and 1,000,000,000.00");
        }
        try {
            return amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new RuntimeException("Amount must be in whole cents");
        }
    }

    /**
     * Applies {@code delta} with a single atomic $inc. A debit only matches while the
     * stored balance covers it, so concurrent requests cannot overdraw the account.
     */
    private void adjustBalance(Account account, BigDecimal delta) {
        Criteria criteria = Criteria.where("_id").is(account.getId());
        if (delta.signum() < 0) {
            criteria = criteria.and("balance").gte(new Decimal128(delta.negate()));
        }
        Account updated = mongoTemplate.findAndModify(
                new Query(criteria),
                new Update().inc("balance", new Decimal128(delta)),
                FindAndModifyOptions.options().returnNew(true),
                Account.class);
        if (updated == null) {
            throw new RuntimeException("Insufficient funds");
        }
        account.setBalance(updated.getBalance());
    }

}
