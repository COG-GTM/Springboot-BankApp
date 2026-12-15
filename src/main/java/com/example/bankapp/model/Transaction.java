package com.example.bankapp.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Document("transactions")
@CompoundIndex(name = "account_timestamp_id", def = "{'accountId': 1, 'timestamp': -1, '_id': -1}")
public class Transaction {

    @Id
    private String id;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal amount;

    /** Human-readable label shown on the transactions page, e.g. "Transfer Out to bob". */
    private String type;

    private LocalDateTime timestamp;

    @Field(targetType = FieldType.OBJECT_ID)
    private String accountId;

    private TransactionCategory category;

    /** Username of the other account for transfers; null for deposits and withdrawals. */
    private String counterparty;

    public Transaction() {

    }

    public Transaction(BigDecimal amount, String type, LocalDateTime timestamp, String accountId,
                       TransactionCategory category, String counterparty) {
        this.amount = amount;
        this.type = type;
        this.timestamp = timestamp;
        this.accountId = accountId;
        this.category = category;
        this.counterparty = counterparty;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(LocalDateTime timestamp) {
        this.timestamp = timestamp;
    }

    public String getAccountId() {
        return accountId;
    }

    public void setAccountId(String accountId) {
        this.accountId = accountId;
    }

    public TransactionCategory getCategory() {
        return category;
    }

    public void setCategory(TransactionCategory category) {
        this.category = category;
    }

    public String getCounterparty() {
        return counterparty;
    }

    public void setCounterparty(String counterparty) {
        this.counterparty = counterparty;
    }
}
