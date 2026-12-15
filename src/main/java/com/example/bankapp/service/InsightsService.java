package com.example.bankapp.service;

import com.example.bankapp.dto.InsightsSummary;
import com.example.bankapp.model.Account;
import com.example.bankapp.model.Transaction;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationOperation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the Account Insights summary from a single aggregation over the signed-in user's
 * transactions: {@code $match} on the account, then one {@code $facet} that computes the
 * per-category totals, the monthly money in/out and the top counterparties in the same round trip.
 */
@Service
public class InsightsService {

    static final int MONTHS = 6;
    static final int TOP_COUNTERPARTIES = 5;

    private static final List<String> MONEY_IN = Arrays.asList("DEPOSIT", "TRANSFER_IN");
    private static final List<String> MONEY_OUT = Arrays.asList("WITHDRAWAL", "TRANSFER_OUT");
    private static final List<String> TRANSFERS = Arrays.asList("TRANSFER_IN", "TRANSFER_OUT");

    private final MongoTemplate mongoTemplate;

    public InsightsService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public InsightsSummary summaryFor(Account account) {
        ZoneId zone = ZoneId.systemDefault();
        YearMonth currentMonth = YearMonth.now(zone);
        YearMonth firstMonth = currentMonth.minusMonths(MONTHS - 1);
        Date windowStart = Date.from(firstMonth.atDay(1).atStartOfDay(zone).toInstant());

        Aggregation pipeline = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("accountId").is(new ObjectId(account.getId()))),
                facet(windowStart, zone.getId()));
        Document result = mongoTemplate
                .aggregate(pipeline, mongoTemplate.getCollectionName(Transaction.class), Document.class)
                .getUniqueMappedResult();

        return new InsightsSummary(
                account.getUsername(),
                money(account.getBalance()),
                "MongoDB",
                totals(result.getList("totals", Document.class)),
                monthly(result.getList("monthly", Document.class), firstMonth),
                counterparties(result.getList("topCounterparties", Document.class)));
    }

    private static AggregationOperation facet(Date windowStart, String timezone) {
        Document totals = new Document("$group", new Document("_id", "$category")
                .append("total", new Document("$sum", "$amount")));

        List<Document> monthly = Arrays.asList(
                new Document("$match", new Document("timestamp", new Document("$gte", windowStart))),
                new Document("$group", new Document("_id", new Document("$dateToString", new Document("format", "%Y-%m")
                        .append("date", "$timestamp")
                        .append("timezone", timezone)))
                        .append("moneyIn", new Document("$sum", new Document("$cond", Arrays.asList(
                                new Document("$in", Arrays.asList("$category", MONEY_IN)), "$amount", 0))))
                        .append("moneyOut", new Document("$sum", new Document("$cond", Arrays.asList(
                                new Document("$in", Arrays.asList("$category", MONEY_OUT)), "$amount", 0))))),
                new Document("$sort", new Document("_id", 1)));

        List<Document> topCounterparties = Arrays.asList(
                new Document("$match", new Document("category", new Document("$in", TRANSFERS))
                        .append("counterparty", new Document("$ne", null))),
                new Document("$group", new Document("_id", new Document("username", "$counterparty")
                        .append("direction", new Document("$cond", Arrays.asList(
                                new Document("$eq", Arrays.asList("$category", "TRANSFER_IN")), "IN", "OUT"))))
                        .append("total", new Document("$sum", "$amount"))
                        .append("count", new Document("$sum", 1))),
                new Document("$sort", new Document("total", -1).append("_id.username", 1).append("_id.direction", 1)),
                new Document("$limit", TOP_COUNTERPARTIES));

        Document stage = new Document("$facet", new Document("totals", Collections.singletonList(totals))
                .append("monthly", monthly)
                .append("topCounterparties", topCounterparties));
        return context -> stage;
    }

    private static InsightsSummary.Totals totals(List<Document> rows) {
        Map<String, BigDecimal> byCategory = new HashMap<>();
        for (Document row : rows) {
            byCategory.put(String.valueOf(row.get("_id")), money(row.get("total")));
        }
        BigDecimal zero = money(null);
        return new InsightsSummary.Totals(
                byCategory.getOrDefault("DEPOSIT", zero),
                byCategory.getOrDefault("WITHDRAWAL", zero),
                byCategory.getOrDefault("TRANSFER_IN", zero),
                byCategory.getOrDefault("TRANSFER_OUT", zero));
    }

    private static List<InsightsSummary.MonthlyFlow> monthly(List<Document> rows, YearMonth firstMonth) {
        Map<String, Document> byMonth = new HashMap<>();
        for (Document row : rows) {
            byMonth.put(row.getString("_id"), row);
        }
        List<InsightsSummary.MonthlyFlow> months = new ArrayList<>();
        for (int i = 0; i < MONTHS; i++) {
            String month = firstMonth.plusMonths(i).toString();
            Document row = byMonth.getOrDefault(month, new Document());
            months.add(new InsightsSummary.MonthlyFlow(month, money(row.get("moneyIn")), money(row.get("moneyOut"))));
        }
        return months;
    }

    private static List<InsightsSummary.Counterparty> counterparties(List<Document> rows) {
        List<InsightsSummary.Counterparty> result = new ArrayList<>();
        for (Document row : rows) {
            Document id = row.get("_id", Document.class);
            result.add(new InsightsSummary.Counterparty(
                    id.getString("username"),
                    id.getString("direction"),
                    money(row.get("total")),
                    ((Number) row.get("count")).longValue()));
        }
        return result;
    }

    private static BigDecimal money(Object value) {
        BigDecimal amount;
        if (value instanceof Decimal128) {
            amount = ((Decimal128) value).bigDecimalValue();
        } else if (value instanceof BigDecimal) {
            amount = (BigDecimal) value;
        } else if (value instanceof Number) {
            amount = new BigDecimal(value.toString());
        } else {
            amount = BigDecimal.ZERO;
        }
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
