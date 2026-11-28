package com.candidate_manager.catalog.infrastructure;

import org.postgresql.PGConnection;

import java.io.IOException;
import java.io.StringReader;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.stream.Collectors;

final class CopyRows {

    private static final String NULL_VALUE = "\\N";

    private final String table;
    private final String columns;
    private final StringBuilder rows = new StringBuilder();

    CopyRows(String table, String... columns) {
        this.table = table;
        this.columns = String.join(", ", columns);
    }

    void add(Object... values) {
        rows.append(Arrays.stream(values).map(CopyRows::formatted).collect(Collectors.joining("\t"))).append('\n');
    }

    void copyInto(Connection connection) throws SQLException, IOException {
        connection.unwrap(PGConnection.class).getCopyAPI()
                .copyIn("COPY " + table + " (" + columns + ") FROM STDIN", new StringReader(rows.toString()));
    }

    private static String formatted(Object value) {
        if (value == null) {
            return NULL_VALUE;
        }
        return value.toString()
                .replace("\\", "\\\\")
                .replace("\t", "\\t")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }
}
