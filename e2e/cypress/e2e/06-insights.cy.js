describe("Account Insights", () => {
  const user = Cypress.env("seededUser");
  const counterparty = Cypress.env("seededRecipient");
  const password = Cypress.env("seededPassword");
  const summaryUrl = /\/(api\/insights\/summary|mock\/insights-summary\.json)$/;
  const usd = (n) => new Intl.NumberFormat("en-US", { style: "currency", currency: "USD" }).format(n);

  it("is linked from the dashboard and transactions pages", () => {
    cy.login(user, password);
    cy.visit("/dashboard");
    cy.get('nav a[href="/insights"]').should("contain", "Insights");
    cy.visit("/transactions");
    cy.get('nav a[href="/insights"]').should("contain", "Insights").click();
    cy.location("pathname").should("eq", "/insights");
  });

  it("shows the seeded user's KPIs, monthly chart and counterparties", () => {
    cy.login(user, password);
    cy.intercept("GET", summaryUrl).as("summary");
    cy.visit("/insights");

    cy.wait("@summary").then(({ response }) => {
      const summary = response.body;
      expect(summary.username).to.eq(user);
      // Earlier specs add deposits/transfers for the seeded user, so seed totals are a floor.
      expect(summary.totals.deposits).to.be.at.least(1000);
      expect(summary.totals.withdrawals).to.be.at.least(300);
      expect(summary.totals.transfersOut).to.be.at.least(200);
      expect(summary.monthly).to.have.length(6);
      expect(summary.topCounterparties.length).to.be.within(1, 5);

      cy.get('[data-testid="kpi-deposits"]').should("contain", usd(summary.totals.deposits));
      cy.get('[data-testid="kpi-withdrawals"]').should("contain", usd(summary.totals.withdrawals));
      cy.get('[data-testid="kpi-transfers-in"]').should("contain", usd(summary.totals.transfersIn));
      cy.get('[data-testid="kpi-transfers-out"]').should("contain", usd(summary.totals.transfersOut));

      cy.get('[data-testid="datastore-badge"]')
        .should("be.visible")
        .and("contain", "Powered by")
        .and("contain", summary.dataStore);
    });

    cy.get('[data-testid="monthly-chart"]').should("be.visible");
    cy.window().its("insightsChart.data.labels").should("have.length", 6);
    cy.window().its("insightsChart.data.datasets").should((datasets) => {
      const total = (i) => datasets[i].data.reduce((sum, v) => sum + v, 0);
      // Seeded activity is dated within the last few days, so both series have bars.
      expect(total(0), "money in").to.be.at.least(1000);
      expect(total(1), "money out").to.be.at.least(500);
    });

    cy.get('[data-testid="counterparties-table"] tbody tr')
      .filter(`:contains("${counterparty}")`)
      .should("have.length.at.least", 1)
      .first()
      .should("have.attr", "data-direction", "OUT")
      .and("contain", "Sent to");

    cy.get('[data-testid="insights-empty"]').should("not.be.visible");
  });

  it("renders the empty state when the summary has no activity", () => {
    cy.login(user, password);
    const zeros = { moneyIn: 0, moneyOut: 0 };
    cy.intercept("GET", summaryUrl, {
      body: {
        username: user,
        balance: 0,
        dataStore: "MongoDB",
        totals: { deposits: 0, withdrawals: 0, transfersIn: 0, transfersOut: 0 },
        monthly: ["2026-07", "2026-08", "2026-09", "2026-10", "2026-11", "2026-12"].map((month) => ({ month, ...zeros })),
        topCounterparties: [],
      },
    }).as("summary");
    cy.visit("/insights");
    cy.wait("@summary");

    cy.get('[data-testid="insights-empty"]').should("be.visible").and("contain", "No activity yet");
    cy.get('[data-testid="kpi-deposits"]').should("contain", "$0.00");
    cy.get('[data-testid="monthly-chart"]').should("not.be.visible");
    cy.get('[data-testid="counterparties-table"]').should("not.be.visible");
    cy.get('[data-testid="datastore-badge"]').should("contain", "MongoDB");
  });

  it("shows the empty state for a newly registered user (real backend)", () => {
    const username = `cy_insights_${Date.now()}`;
    const newPassword = "Secret123!";
    cy.visit("/register");
    cy.get('input[name="username"]').type(username);
    cy.get('input[name="password"]').type(newPassword, { log: false });
    cy.get('button[type="submit"]').click();
    cy.location("pathname").should("eq", "/login");

    cy.login(username, newPassword);
    cy.intercept("GET", summaryUrl).as("summary");
    cy.visit("/insights");
    cy.wait("@summary").its("response.body.username").should("eq", username);
    cy.get('[data-testid="insights-empty"]').should("be.visible");
    cy.get('[data-testid="monthly-chart"]').should("not.be.visible");
  });
});
