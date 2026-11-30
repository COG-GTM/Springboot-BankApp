package com.example.bankapp.config;

import java.sql.DatabaseMetaData;
import java.sql.SQLException;

import org.hibernate.dialect.MySQLDialect;
import org.hibernate.engine.jdbc.dialect.spi.DialectResolutionInfo;
import org.hibernate.engine.jdbc.env.spi.IdentifierCaseStrategy;
import org.hibernate.engine.jdbc.env.spi.IdentifierHelper;
import org.hibernate.engine.jdbc.env.spi.IdentifierHelperBuilder;

/**
 * MySQL dialect for use with MariaDB Connector/J. The driver reports no identifier case
 * strategy, so plain MySQLDialect looks tables up in upper case and schema update fails to
 * find existing tables. Mirrors the fix Hibernate's MariaDBDialect applies.
 */
public class MariaDbDriverMySQLDialect extends MySQLDialect {

    public MariaDbDriverMySQLDialect() {
        super();
    }

    public MariaDbDriverMySQLDialect(DialectResolutionInfo info) {
        super(info);
    }

    @Override
    public IdentifierHelper buildIdentifierHelper(IdentifierHelperBuilder builder, DatabaseMetaData metadata)
            throws SQLException {
        builder.setUnquotedCaseStrategy(IdentifierCaseStrategy.MIXED);
        builder.setQuotedCaseStrategy(IdentifierCaseStrategy.MIXED);
        return super.buildIdentifierHelper(builder, metadata);
    }
}
