import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One-time copy of Pelagic's H2 file into an empty, already-migrated PostgreSQL
 * database.
 *
 * <p>This is deliberately not a general database migrator. It knows the twelve
 * application tables, copies them in foreign-key order, preserves their ids and
 * then advances the PostgreSQL identity sequences. Flyway's history table is
 * not copied: the target database gets its own history from Flyway.
 *
 * <p>The target must be empty. Pass {@code --replace} only when you mean to
 * throw away whatever is already there.
 *
 * <p>Run it through {@code tools/copy-h2-to-postgres.ps1}, which assembles the
 * classpath from the local Maven repository and compiles this file.
 */
public final class CopyH2ToPostgres {

    /** Parents before children. Keep this list in sync with the migrations. */
    private static final String[] TABLES = {
        "users",
        "resumes",
        "sourced_jobs",
        "tracked_jobs",
        "tracked_job_events",
        "application_profiles",
        "subscriptions",
        "application_usage",
        "application_runs",
        "application_run_events",
        "application_tasks",
        "sourced_job_matches",
    };

    private CopyH2ToPostgres() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            System.err.println(
                "usage: CopyH2ToPostgres <h2-url> <pg-url> <pg-user> [pg-password] [--replace]");
            System.exit(2);
        }

        String h2Url = args[0];
        String pgUrl = args[1];
        String pgUser = args[2];
        int next = 3;
        String pgPassword = "";
        if (args.length > next && !args[next].startsWith("--")) {
            pgPassword = args[next];
            next++;
        }
        boolean replace = args.length > next && "--replace".equals(args[next]);

        try (Connection h2 = DriverManager.getConnection(h2Url, "SA", "");
             Connection pg = DriverManager.getConnection(pgUrl, pgUser, pgPassword)) {

            pg.setAutoCommit(false);
            try {
                requireSchema(pg);
                if (!replace) {
                    requireEmpty(pg);
                } else {
                    truncate(pg);
                }

                long total = 0;
                for (String table : TABLES) {
                    long copied = copy(h2, pg, table);
                    total += copied;
                    System.out.printf("  %-24s %6d row(s)%n", table, copied);
                }

                resetIdentities(pg);
                pg.commit();
                System.out.printf("Copied %d row(s) across %d table(s).%n", total, TABLES.length);
            } catch (Exception error) {
                pg.rollback();
                throw error;
            }
        }
    }

    private static void requireSchema(Connection pg) throws SQLException {
        for (String table : TABLES) {
            try (ResultSet found = pg.getMetaData().getTables(null, "public", table, new String[] {"TABLE"})) {
                if (!found.next()) {
                    throw new IllegalStateException(
                        "Target table \"" + table + "\" is missing. Start the backend once against "
                            + "this database so Flyway can create the schema, then stop it and retry.");
                }
            }
        }
    }

    private static void requireEmpty(Connection pg) throws SQLException {
        for (String table : TABLES) {
            try (Statement statement = pg.createStatement();
                 ResultSet rows = statement.executeQuery("select count(*) from \"" + table + "\"")) {
                rows.next();
                long count = rows.getLong(1);
                if (count > 0) {
                    throw new IllegalStateException(
                        "Target table \"" + table + "\" already has " + count
                            + " row(s). Point at an empty database, or pass --replace to overwrite it.");
                }
            }
        }
    }

    private static void truncate(Connection pg) throws SQLException {
        // Children first is not required with CASCADE, but it keeps the intent
        // visible and works on a database where a trigger is disabled.
        StringBuilder sql = new StringBuilder("truncate table ");
        for (int i = TABLES.length - 1; i >= 0; i--) {
            if (i != TABLES.length - 1) sql.append(", ");
            sql.append('"').append(TABLES[i]).append('"');
        }
        sql.append(" restart identity cascade");
        try (Statement statement = pg.createStatement()) {
            statement.execute(sql.toString());
        }
    }

    private static long copy(Connection h2, Connection pg, String table) throws SQLException {
        Map<String, Integer> targetTypes = targetColumnTypes(pg, table);

        try (Statement select = h2.createStatement();
             ResultSet rows = select.executeQuery("select * from \"" + table.toUpperCase(Locale.ROOT) + "\"")) {

            ResultSetMetaData metadata = rows.getMetaData();
            int columns = metadata.getColumnCount();

            List<String> names = new ArrayList<>(columns);
            StringBuilder insert = new StringBuilder("insert into \"").append(table).append("\" (");
            StringBuilder values = new StringBuilder("values (");
            for (int i = 1; i <= columns; i++) {
                String name = metadata.getColumnName(i).toLowerCase(Locale.ROOT);
                if (!targetTypes.containsKey(name)) {
                    throw new IllegalStateException(
                        "Column " + table + "." + name + " exists in H2 but not in PostgreSQL");
                }
                names.add(name);
                if (i > 1) {
                    insert.append(", ");
                    values.append(", ");
                }
                insert.append('"').append(name).append('"');
                values.append('?');
            }
            insert.append(") ").append(values).append(')');

            long copied = 0;
            try (PreparedStatement statement = pg.prepareStatement(insert.toString())) {
                while (rows.next()) {
                    for (int i = 1; i <= columns; i++) {
                        Object value = rows.getObject(i);
                        if (value == null) {
                            statement.setNull(i, targetTypes.get(names.get(i - 1)));
                        } else {
                            statement.setObject(i, value);
                        }
                    }
                    statement.addBatch();
                    copied++;
                }
                if (copied > 0) {
                    statement.executeBatch();
                }
            }
            return copied;
        }
    }

    private static Map<String, Integer> targetColumnTypes(Connection pg, String table) throws SQLException {
        Map<String, Integer> types = new LinkedHashMap<>();
        DatabaseMetaData metadata = pg.getMetaData();
        try (ResultSet columns = metadata.getColumns(null, "public", table, null)) {
            while (columns.next()) {
                types.put(columns.getString("COLUMN_NAME"), columns.getInt("DATA_TYPE"));
            }
        }
        return types;
    }

    private static void resetIdentities(Connection pg) throws SQLException {
        for (String table : TABLES) {
            // pg_get_serial_sequence understands the identity sequence attached
            // to the column. The third argument is false when the table is empty,
            // so the next insert starts at 1 rather than at a phantom 1.
            String sql = "select setval(pg_get_serial_sequence('" + table + "', 'id'), "
                + "coalesce((select max(id) from \"" + table + "\"), 1), "
                + "exists (select 1 from \"" + table + "\"))";
            try (Statement statement = pg.createStatement();
                 ResultSet result = statement.executeQuery(sql)) {
                result.next();
            }
        }
    }
}
