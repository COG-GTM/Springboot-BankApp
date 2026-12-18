# BNY institutional banking demo

This is a synthetic demonstration, not an official BNY service. The UI uses BNY's
current navy/teal identity and the public logo from
https://www.bny.com/corporate/global/en.html (retrieved December 2026).
All styles, scripts and the logo are served locally, including before sign-in.

## Start and seed

Use Java 17 and a disposable MySQL database. Set the usual Spring datasource
environment variables if it is not the local database in application.properties.
Do not enable the demo profile on production or shared customer data.

Provide a locally chosen password of at least 12 characters through
`BNY_DEMO_PASSWORD` (not in source control), then run:

```sh
./mvnw spring-boot:run -Dspring-boot.run.profiles=demo
```

The profile creates these synthetic accounts and eight transactions:

| Username | Role in the demo | Starting USD balance |
| --- | --- | ---: |
| bny.treasury | Institutional cash / primary presenter login | 12,845,000.00 |
| bny.settlement | Settlement counterparty / transfer recipient | 4,250,000.00 |
| bny.liquidity | Liquidity reserve | 8,750,000.00 |

Every account uses the supplied password, stored with bcrypt. Ledger entries
reconcile to these balances, including the paired treasury-to-settlement transfer.
Dates are relative to the seeding day. Sign in at http://localhost:8080/login.

Normal restarts preserve demo activity and passwords. To explicitly re-seed,
stop the app and run it again with `BNY_DEMO_RESET=true` and the password supplied.
This resets only these three named synthetic accounts and their transactions;
unrelated accounts are not deleted. Partial fixtures require the explicit reset
option, rather than silently overwriting an existing account.

Without the `demo` profile no accounts are created or changed. The Cypress suite
continues to use its small, deterministic alice/bob fixtures on its separate
disposable database; those are test fixtures, not the presenter dataset.
