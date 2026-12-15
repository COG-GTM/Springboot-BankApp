package com.example.bankapp.service;

import com.example.bankapp.model.Account;
import com.example.bankapp.model.TransactionCategory;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationOperation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the Account Insights summary from one aggregation pipeline:
 * {@code $match} (the user's transactions) then {@code $facet} with
 * totals by category, money in/out per month and top transfer counterparties.
 */
@Service
public class InsightsService {

    static final int MONTHS = 6;
    static final int TOP_COUNTERPARTIES = 5;

    @Autowired
    private AccountService accountService;

    @Autowired
    private MongoTemplate mongoTemplate;

    public Map<String, Object> summaryFor(String username) {
        Account account = accountService.findAccountByUsername(username);
        ZoneId zone = ZoneId.systemDefault();
        YearMonth firstMonth = YearMonth.now(zone).minusMonths(MONTHS - 1);
        Date since = Date.from(firstMonth.atDay(1).atStartOfDay(zone).toInstant());

        Aggregation pipeline = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("accountId").is(account.getId())),
                facetStage(since, mongoTimezone(zone)));
        // $facet always yields exactly one document, even when the user has no transactions.
        Document facets = mongoTemplate.aggregate(pipeline, "transactions", Document.class).getUniqueMappedResult();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("username", account.getUsername());
        summary.put("balance", money(account.getBalance()));
        summary.put("dataStore", "MongoDB");
        summary.put("totals", totals(facets.getList("totals", Document.class)));
        summary.put("monthly", monthly(facets.getList("monthly", Document.class), firstMonth));
        summary.put("topCounterparties", topCounterparties(facets.getList("topCounterparties", Document.class)));
        return summary;
    }

    /** MongoDB accepts Olson IDs and "+hh:mm" offsets, but not "Z" or "GMT+hh:mm". */
    private static String mongoTimezone(ZoneId zone) {
        if (zone.normalized() instanceof ZoneOffset offset) {
            return offset.getTotalSeconds() == 0 ? "+00:00" : offset.getId();
        }
        return zone.getId();
    }

    private AggregationOperation facetStage(Date since, String timezone) {
        List<String> moneyIn = Arrays.asList(TransactionCategory.DEPOSIT.name(), TransactionCategory.TRANSFER_IN.name());
        List<String> moneyOut = Arrays.asList(TransactionCategory.WITHDRAWAL.name(), TransactionCategory.TRANSFER_OUT.name());
        List<String> transfers = Arrays.asList(TransactionCategory.TRANSFER_IN.name(), TransactionCategory.TRANSFER_OUT.name());

        List<Document> totals = Collections.singletonList(
                new Document("$group", new Document("_id", "$category").append("total", new Document("$sum", "$amount"))));

        List<Document> monthly = Arrays.asList(
                new Document("$match", new Document("timestamp", new Document("$gte", since))),
                new Document("$group", new Document("_id",
                        new Document("$dateToString", new Document("format", "%Y-%m")
                                .append("date", "$timestamp")
                                .append("timezone", timezone)))
                        .append("moneyIn", new Document("$sum", new Document("$cond", Arrays.asList(
                                new Document("$in", Arrays.asList("$category", moneyIn)), "$amount", 0))))
                        .append("moneyOut", new Document("$sum", new Document("$cond", Arrays.asList(
                                new Document("$in", Arrays.asList("$category", moneyOut)), "$amount", 0))))));

        List<Document> topCounterparties = Arrays.asList(
                new Document("$match", new Document("category", new Document("$in", transfers))
                        .append("counterparty", new Document("$ne", null))),
                new Document("$group", new Document("_id",
                        new Document("username", "$counterparty").append("category", "$category"))
                        .append("total", new Document("$sum", "$amount"))
                        .append("count", new Document("$sum", 1))),
                new Document("$sort", new Document("total", -1).append("_id.username", 1)),
                new Document("$limit", TOP_COUNTERPARTIES),
                new Document("$project", new Document("_id", 0)
                        .append("username", "$_id.username")
                        .append("direction", new Document("$cond", Arrays.asList(
                                new Document("$eq", Arrays.asList("$_id.category", TransactionCategory.TRANSFER_IN.name())),
                                "IN", "OUT")))
                        .append("total", 1)
                        .append("count", 1)));

        Document facet = new Document("totals", totals)
                .append("monthly", monthly)
                .append("topCounterparties", topCounterparties);
        return context -> new Document("$facet", facet);
    }

    private static Map<String, Object> totals(List<Document> rows) {
        Map<String, BigDecimal> byCategory = new LinkedHashMap<>();
        for (Document row : rows) {
            byCategory.put(String.valueOf(row.get("_id")), money(row.get("total")));
        }
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("deposits", byCategory.getOrDefault(TransactionCategory.DEPOSIT.name(), money(null)));
        totals.put("withdrawals", byCategory.getOrDefault(TransactionCategory.WITHDRAWAL.name(), money(null)));
        totals.put("transfersIn", byCategory.getOrDefault(TransactionCategory.TRANSFER_IN.name(), money(null)));
        totals.put("transfersOut", byCategory.getOrDefault(TransactionCategory.TRANSFER_OUT.name(), money(null)));
        return totals;
    }

    private static List<Map<String, Object>> monthly(List<Document> rows, YearMonth firstMonth) {
        Map<String, Document> byMonth = new LinkedHashMap<>();
        for (Document row : rows) {
            byMonth.put(row.getString("_id"), row);
        }
        List<Map<String, Object>> months = new ArrayList<>();
        for (int i = 0; i < MONTHS; i++) {
            String month = firstMonth.plusMonths(i).toString();
            Document row = byMonth.getOrDefault(month, new Document());
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("month", month);
            entry.put("moneyIn", money(row.get("moneyIn")));
            entry.put("moneyOut", money(row.get("moneyOut")));
            months.add(entry);
        }
        return months;
    }

    private static List<Map<String, Object>> topCounterparties(List<Document> rows) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Document row : rows) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("username", row.getString("username"));
            entry.put("direction", row.getString("direction"));
            entry.put("total", money(row.get("total")));
            entry.put("count", ((Number) row.get("count")).intValue());
            result.add(entry);
        }
        return result;
    }

    private static BigDecimal money(Object value) {
        BigDecimal amount;
        if (value == null) {
            amount = BigDecimal.ZERO;
        } else if (value instanceof Decimal128) {
            amount = ((Decimal128) value).bigDecimalValue();
        } else if (value instanceof BigDecimal) {
            amount = (BigDecimal) value;
        } else {
            amount = new BigDecimal(value.toString());
        }
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
