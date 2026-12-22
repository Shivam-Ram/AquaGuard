package com.waterleak.waterproject.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

@Component
public class LeakReportEnumColumnsMigration implements ApplicationRunner {
    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    public LeakReportEnumColumnsMigration(DataSource dataSource, JdbcTemplate jdbcTemplate) {
        this.dataSource = dataSource;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) throws SQLException {
        List<String> columnsToMigrate = new ArrayList<>();
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metadata = connection.getMetaData();
            if ("MySQL".equalsIgnoreCase(metadata.getDatabaseProductName())) {
                for (String column : List.of("status", "severity")) {
                    try (ResultSet columns = metadata.getColumns(
                            connection.getCatalog(), null, "leak_reports", column)) {
                        if (!columns.next()) {
                            throw new SQLException("Expected leak_reports." + column + " to exist before migration.");
                        }
                        int expectedLength = "status".equals(column) ? 40 : 20;
                        if (!"VARCHAR".equalsIgnoreCase(columns.getString("TYPE_NAME"))
                                || columns.getInt("COLUMN_SIZE") < expectedLength) {
                            columnsToMigrate.add(column);
                        }
                    }
                }
            }
        }
        for (String column : columnsToMigrate) {
            int length = "status".equals(column) ? 40 : 20;
            jdbcTemplate.execute("ALTER TABLE leak_reports MODIFY COLUMN " + column
                    + " VARCHAR(" + length + ") NOT NULL");
        }
    }
}
