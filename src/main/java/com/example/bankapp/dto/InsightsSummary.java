package com.example.bankapp.dto;

import java.math.BigDecimal;
import java.util.List;

/** Response body of GET /api/insights/summary. Amounts carry scale 2 so they serialize as e.g. 500.00. */
public class InsightsSummary {

    public final String username;
    public final BigDecimal balance;
    public final String dataStore;
    public final Totals totals;
    public final List<MonthlyFlow> monthly;
    public final List<Counterparty> topCounterparties;

    public InsightsSummary(String username, BigDecimal balance, String dataStore, Totals totals,
                           List<MonthlyFlow> monthly, List<Counterparty> topCounterparties) {
        this.username = username;
        this.balance = balance;
        this.dataStore = dataStore;
        this.totals = totals;
        this.monthly = monthly;
        this.topCounterparties = topCounterparties;
    }

    public static class Totals {
        public final BigDecimal deposits;
        public final BigDecimal withdrawals;
        public final BigDecimal transfersIn;
        public final BigDecimal transfersOut;

        public Totals(BigDecimal deposits, BigDecimal withdrawals, BigDecimal transfersIn, BigDecimal transfersOut) {
            this.deposits = deposits;
            this.withdrawals = withdrawals;
            this.transfersIn = transfersIn;
            this.transfersOut = transfersOut;
        }
    }

    public static class MonthlyFlow {
        public final String month;
        public final BigDecimal moneyIn;
        public final BigDecimal moneyOut;

        public MonthlyFlow(String month, BigDecimal moneyIn, BigDecimal moneyOut) {
            this.month = month;
            this.moneyIn = moneyIn;
            this.moneyOut = moneyOut;
        }
    }

    public static class Counterparty {
        public final String username;
        public final String direction;
        public final BigDecimal total;
        public final long count;

        public Counterparty(String username, String direction, BigDecimal total, long count) {
            this.username = username;
            this.direction = direction;
            this.total = total;
            this.count = count;
        }
    }
}
