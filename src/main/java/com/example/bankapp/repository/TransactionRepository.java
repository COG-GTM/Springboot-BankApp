package com.example.bankapp.repository;

import com.example.bankapp.model.Transaction;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface TransactionRepository extends MongoRepository<Transaction, String> {
    List<Transaction> findByAccountIdOrderByTimestampDescIdDesc(String accountId);
}
