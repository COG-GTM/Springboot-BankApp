// Deterministic seed data for the Cypress smoke suite (MongoDB, mongosh script).
//
//   e2e stack:  npm run stack:seed            (run from e2e/)
//   local:      docker exec -i bankapp-mongo mongosh --quiet bankappdb < e2e/seed/seed.js
//
// Applied after the application has started (Spring Data creates the
// collections and indexes on boot). Safe to re-run: it removes the fixture
// accounts (alice, bob) and their transactions, then recreates them.
//
// Timestamps are relative to "now" (deposit 3 months ago, withdrawal 2 months
// ago, transfer last month) so the Insights "last 6 months" chart has data.
//
// Every seeded account uses the password  Password123!
// (bcrypt, cost 10 - the same encoder SecurityConfig uses).

const PASSWORD_HASH = "$2b$10$N2I.J1BcpYjpXRyHZA.HROyIvF5lClCEPMp3EQa/AtL3f8N9E3jEy";
const ALICE_ID = ObjectId("65a000000000000000000001");
const BOB_ID = ObjectId("65a000000000000000000002");

// Written to also work when piped into the mongosh REPL: no line may start with "."
const now = new Date();
const monthsAgo = (months, day, hour, minute) => new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth() - months, day, hour, minute));

const fixtureIds = db.accounts.find({ username: { $in: ["alice", "bob"] } }, { _id: 1 }).toArray().map((account) => account._id).concat([ALICE_ID, BOB_ID]);
let result = db.transactions.deleteMany({ accountId: { $in: fixtureIds } });
result = db.accounts.deleteMany({ _id: { $in: fixtureIds } });

result = db.accounts.insertMany([
  { _id: ALICE_ID, username: "alice", password: PASSWORD_HASH, balance: NumberDecimal("500.00") },
  { _id: BOB_ID, username: "bob", password: PASSWORD_HASH, balance: NumberDecimal("100.00") },
]);

result = db.transactions.insertMany([
  { amount: NumberDecimal("1000.00"), type: "Deposit", timestamp: monthsAgo(3, 5, 9, 0),
    accountId: ALICE_ID, category: "DEPOSIT", counterparty: null },
  { amount: NumberDecimal("300.00"), type: "Withdrawal", timestamp: monthsAgo(2, 6, 10, 30),
    accountId: ALICE_ID, category: "WITHDRAWAL", counterparty: null },
  { amount: NumberDecimal("200.00"), type: "Transfer Out to bob", timestamp: monthsAgo(1, 7, 11, 15),
    accountId: ALICE_ID, category: "TRANSFER_OUT", counterparty: "bob" },
  { amount: NumberDecimal("200.00"), type: "Transfer In from alice", timestamp: monthsAgo(1, 7, 11, 15),
    accountId: BOB_ID, category: "TRANSFER_IN", counterparty: "alice" },
  { amount: NumberDecimal("100.00"), type: "Withdrawal", timestamp: monthsAgo(1, 8, 14, 45),
    accountId: BOB_ID, category: "WITHDRAWAL", counterparty: null },
]);

print(`Seeded alice and bob (${db.transactions.countDocuments({ accountId: { $in: [ALICE_ID, BOB_ID] } })} transactions) into ${db.getName()}`);
