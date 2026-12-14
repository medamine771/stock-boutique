package db.migration;

import java.sql.Connection;
import java.sql.SQLException;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

public class V2__PrivateInventories extends BaseJavaMigration {
    @Override
    public void migrate(Context context) throws SQLException {
        Connection connection = context.getConnection();
        String oldConstraint = findSkuConstraint(connection);
        String quote = connection.getMetaData().getIdentifierQuoteString();
        String quotedConstraint = quote + oldConstraint.replace(quote, quote + quote) + quote;

        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE stock_account (
                        id UUID PRIMARY KEY,
                        username VARCHAR(64) UNIQUE,
                        password_hash VARCHAR(60),
                        CHECK ((username IS NULL AND password_hash IS NULL)
                               OR (username IS NOT NULL AND password_hash IS NOT NULL))
                    )
                    """);
            statement.execute("INSERT INTO stock_account (id) VALUES ('00000000-0000-0000-0000-000000000001')");
            statement.execute("""
                    ALTER TABLE product ADD COLUMN owner_id UUID DEFAULT '00000000-0000-0000-0000-000000000001'
                        NOT NULL REFERENCES stock_account(id)
                    """);
            statement.execute("ALTER TABLE product ALTER COLUMN owner_id DROP DEFAULT");
            statement.execute("ALTER TABLE product DROP CONSTRAINT " + quotedConstraint);
            statement.execute("ALTER TABLE product ADD CONSTRAINT product_owner_sku_key UNIQUE (owner_id, sku)");
            statement.execute("CREATE INDEX product_owner_id_idx ON product (owner_id, id DESC)");
        }
    }

    private String findSkuConstraint(Connection connection) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT c.constraint_name
                FROM information_schema.table_constraints c
                JOIN information_schema.key_column_usage k
                  ON c.constraint_catalog = k.constraint_catalog AND c.constraint_schema = k.constraint_schema
                  AND c.constraint_name = k.constraint_name AND c.table_name = k.table_name
                WHERE c.table_schema = current_schema AND LOWER(c.table_name) = 'product'
                  AND c.constraint_type = 'UNIQUE' AND LOWER(k.column_name) = 'sku'
                """); var result = query.executeQuery()) {
            if (!result.next()) {
                throw new SQLException("Missing unique constraint on the original product SKU.");
            }
            return result.getString(1);
        }
    }
}
