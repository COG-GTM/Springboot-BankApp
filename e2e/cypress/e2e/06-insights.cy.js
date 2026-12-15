describe("Insights", () => {
  const user = Cypress.env("seededUser");
  const recipient = Cypress.env("seededRecipient");
  const password = Cypress.env("seededPassword");

  const kpiValue = (testId) =>
    cy
      .get(`[data-testid="${testId}"] [data-testid="kpi-value"]`)
      .should("have.attr", "data-value")
      .then(Number);

  it("is linked from the dashboard and transactions nav", () => {
    cy.login(user, password);
    ["/dashboard", "/transactions"].forEach((page) => {
      cy.visit(page);
      cy.get("nav").contains("a", "Insights").should("have.attr", "href", "/insights");
    });
  });

  it("shows alice's KPIs, monthly chart and top counterparties", () => {
    cy.login(user, password);
    cy.visit("/insights");

    cy.get('[data-testid="insights-root"]').should("have.attr", "data-state", "ready");
    cy.contains("h2", `Account Insights for ${user}`).should("be.visible");
    cy.get('[data-testid="datastore-badge"]')
      .should("be.visible")
      .and("contain", "Powered by MongoDB aggregation")
      .and("contain", "MongoDB");

    // Specs 04/05 add to alice's seed activity, so the seed totals are a floor.
    kpiValue("kpi-deposits").should("be.gte", 1000);
    kpiValue("kpi-withdrawals").should("be.gte", 300);
    kpiValue("kpi-transfers-in").should("be.gte", 0);
    kpiValue("kpi-transfers-out").should("be.gte", 200);
    cy.get('[data-testid="kpi-deposits"]').should("be.visible").and("contain", "$");

    cy.get('[data-testid="monthly-chart"]')
      .should("be.visible")
      .and(($canvas) => {
        expect($canvas[0].width).to.be.greaterThan(0);
        expect($canvas[0].height).to.be.greaterThan(0);
      });

    cy.get('[data-testid="counterparties-table"]').should("be.visible");
    cy.get('[data-testid="counterparties-table"] tbody tr')
      .should("have.length.within", 1, 5)
      .filter(`[data-username="${recipient}"]`)
      .should("have.length", 1)
      .and("contain", "Sent");
    cy.get('[data-testid="insights-empty"]').should("not.be.visible");
  });

  it("shows an empty state for a new user with no transactions", () => {
    // Needs the real /api/insights/summary; the static mock always returns alice's data.
    const username = `cy_insights_${Date.now()}`;
    const newPassword = "Secret123!";

    cy.visit("/register");
    cy.get('input[name="username"]').type(username);
    cy.get('input[name="password"]').type(newPassword, { log: false });
    cy.get('button[type="submit"]').click();
    cy.location("pathname").should("eq", "/login");

    cy.login(username, newPassword);
    cy.visit("/insights");

    cy.get('[data-testid="insights-root"]').should("have.attr", "data-state", "empty");
    cy.get('[data-testid="insights-empty"]').should("be.visible").and("contain", "No activity yet");
    kpiValue("kpi-deposits").should("eq", 0);
    kpiValue("kpi-withdrawals").should("eq", 0);
    kpiValue("kpi-transfers-in").should("eq", 0);
    kpiValue("kpi-transfers-out").should("eq", 0);
    cy.get('[data-testid="monthly-chart"]').should("not.be.visible");
    cy.get('[data-testid="counterparties-table"]').should("not.be.visible");
  });
});
