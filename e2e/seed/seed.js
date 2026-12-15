// Deterministic seed data for the Cypress smoke suite (mongosh script).
// Applied after the application has started (Spring Data creates the
// collections and the unique username index on boot), so this file only
// touches documents, never indexes. Safe to re-run: it wipes and recreates
// the fixture accounts and their transactions.
//
// Every seeded account uses the password  Password123!
// (bcrypt, cost 10 - the same encoder SecurityConfig uses).

const PASSWORD = "$2b$10$N2I.J1BcpYjpXRyHZA.HROyIvF5lClCEPMp3EQa/AtL3f8N9E3jEy";
const ALICE = ObjectId("000000000000000000000001");
const BOB = ObjectId("000000000000000000000002");

db.transactions.deleteMany({});
db.accounts.deleteMany({});

db.accounts.insertMany([
  { _id: ALICE, username: "alice", password: PASSWORD, balance: NumberDecimal("500.00") },
  { _id: BOB,   username: "bob",   password: PASSWORD, balance: NumberDecimal("100.00") },
]);

// Timestamps are relative to now so the activity falls inside the Insights six-month window.
const daysAgo = (days) => new Date(Date.now() - days * 24 * 60 * 60 * 1000);

// accountId holds the account's ObjectId as a hex string (Transaction.accountId is a plain String field).
db.transactions.insertMany([
  { _id: ObjectId("000000000000000000000101"), amount: NumberDecimal("1000.00"), type: "Deposit",                category: "DEPOSIT",      counterparty: null,    timestamp: daysAgo(5), accountId: ALICE.toHexString() },
  { _id: ObjectId("000000000000000000000102"), amount: NumberDecimal("300.00"),  type: "Withdrawal",             category: "WITHDRAWAL",   counterparty: null,    timestamp: daysAgo(4), accountId: ALICE.toHexString() },
  { _id: ObjectId("000000000000000000000103"), amount: NumberDecimal("200.00"),  type: "Transfer Out to bob",    category: "TRANSFER_OUT", counterparty: "bob",   timestamp: daysAgo(3), accountId: ALICE.toHexString() },
  { _id: ObjectId("000000000000000000000104"), amount: NumberDecimal("200.00"),  type: "Transfer In from alice", category: "TRANSFER_IN",  counterparty: "alice", timestamp: daysAgo(3), accountId: BOB.toHexString() },
  { _id: ObjectId("000000000000000000000105"), amount: NumberDecimal("100.00"),  type: "Withdrawal",             category: "WITHDRAWAL",   counterparty: null,    timestamp: daysAgo(2), accountId: BOB.toHexString() },
]);

print(`Seeded ${db.accounts.countDocuments()} accounts and ${db.transactions.countDocuments()} transactions`);
