package fr.stock;

import static fr.stock.StockModels.*;

import java.io.PrintWriter;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
class Inventory {
    private static final RowMapper<Product> PRODUCT = (row, number) -> new Product(
            row.getLong("id"), row.getString("sku"), row.getString("name"), row.getString("category"),
            row.getInt("stock"), row.getInt("alert_threshold"));

    private static final RowMapper<Movement> MOVEMENT = (row, number) -> new Movement(
            row.getLong("id"), row.getLong("product_id"), row.getString("sku"), row.getString("name"),
            Direction.valueOf(row.getString("direction")), row.getInt("quantity"),
            row.getInt("resulting_stock"), row.getString("note"), row.getObject("created_at", OffsetDateTime.class));

    private static final String MOVEMENT_SELECT = """
            SELECT m.id, m.product_id, p.sku, p.name, m.direction, m.quantity,
                   m.resulting_stock, m.note, m.created_at
            FROM stock_movement m JOIN product p ON p.id = m.product_id
            """;

    private final JdbcClient jdbc;

    Inventory(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Summary summary(UUID owner) {
        return jdbc.sql("""
                SELECT COUNT(*) AS products, COALESCE(SUM(stock), 0) AS units,
                       COUNT(CASE WHEN stock > 0 AND stock <= alert_threshold THEN 1 END) AS low,
                       COUNT(CASE WHEN stock = 0 THEN 1 END) AS out_count
                FROM product WHERE owner_id = :owner
                """).param("owner", owner).query((row, number) -> new Summary(row.getLong("products"), row.getLong("units"),
                row.getLong("low"), row.getLong("out_count"))).single();
    }

    ResultPage<Product> products(UUID owner, String search, StockStatus status, int page, int size) {
        String stockCondition = switch (status) {
            case ALL -> "";
            case LOW -> " AND stock > 0 AND stock <= alert_threshold";
            case OUT -> " AND stock = 0";
        };
        String pattern = "%" + search.strip().toLowerCase(Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        var items = jdbc.sql("""
                SELECT id, sku, name, category, stock, alert_threshold FROM product
                WHERE owner_id = :owner AND (LOWER(name) LIKE :pattern ESCAPE '!' OR LOWER(sku) LIKE :pattern ESCAPE '!'
                       OR LOWER(category) LIKE :pattern ESCAPE '!')
                """ + stockCondition + " ORDER BY id DESC LIMIT :limit OFFSET :offset")
                .param("owner", owner).param("pattern", pattern).param("limit", size + 1).param("offset", (long) page * size)
                .query(PRODUCT).list();
        return ResultPage.from(items, page, size);
    }

    Product product(UUID owner, long id) {
        return jdbc.sql("SELECT * FROM product WHERE id = :id AND owner_id = :owner")
                .param("id", id).param("owner", owner).query(PRODUCT)
                .optional().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Produit introuvable."));
    }

    @Transactional
    public Product create(UUID owner, ProductInput input) {
        var key = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO product (owner_id, sku, name, category, alert_threshold)
                VALUES (:owner, :sku, :name, :category, :threshold)
                """).params(productParameters(input)).param("owner", owner).update(key, "id");
        return product(owner, key.getKey().longValue());
    }

    @Transactional
    public Product edit(UUID owner, long id, ProductInput input) {
        int changed = jdbc.sql("""
                UPDATE product SET sku = :sku, name = :name, category = :category, alert_threshold = :threshold
                WHERE id = :id AND owner_id = :owner
                """).params(productParameters(input)).param("id", id).param("owner", owner).update();
        if (changed == 0) {
            throw new ResponseStatusException(NOT_FOUND, "Produit introuvable.");
        }
        return product(owner, id);
    }

    ResultPage<Movement> movements(UUID owner, Long productId, int page, int size) {
        var query = jdbc.sql(MOVEMENT_SELECT + " WHERE p.owner_id = :owner"
                + (productId == null ? "" : " AND m.product_id = :productId")
                + " ORDER BY m.id DESC LIMIT :limit OFFSET :offset")
                .param("owner", owner).param("limit", size + 1).param("offset", (long) page * size);
        if (productId != null) {
            query.param("productId", productId);
        }
        return ResultPage.from(query.query(MOVEMENT).list(), page, size);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Movement move(UUID owner, long productId, MovementInput input) {
        int quantity = input.quantity();
        boolean incoming = input.direction() == Direction.IN;
        String update = incoming
                ? "UPDATE product SET stock = stock + :qty WHERE id = :id AND owner_id = :owner AND stock <= 2147483647 - :qty"
                : "UPDATE product SET stock = stock - :qty WHERE id = :id AND owner_id = :owner AND stock >= :qty";
        int changed = jdbc.sql(update).param("qty", quantity).param("id", productId).param("owner", owner).update();
        Product product = product(owner, productId);
        if (changed == 0) {
            throw new ResponseStatusException(CONFLICT, incoming
                    ? "La quantité dépasse la capacité de stockage." : "Stock insuffisant pour cette sortie.");
        }

        var key = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO stock_movement (product_id, direction, quantity, resulting_stock, note)
                VALUES (:id, :direction, :qty, :stock, :note)
                """).param("id", productId).param("direction", input.direction().name()).param("qty", quantity)
                .param("stock", product.stock()).param("note", input.note() == null ? "" : input.note().strip())
                .update(key, "id");
        return jdbc.sql(MOVEMENT_SELECT + " WHERE m.id = :id").param("id", key.getKey().longValue())
                .query(MOVEMENT).single();
    }

    @Transactional(readOnly = true)
    public void export(UUID owner, PrintWriter writer) {
        writer.print("\uFEFFRéférence;Produit;Catégorie;Quantité;Seuil d’alerte\r\n");
        try (var products = jdbc.sql("""
                SELECT id, sku, name, category, stock, alert_threshold
                FROM product WHERE owner_id = :owner ORDER BY id DESC
                """).param("owner", owner).query(PRODUCT).stream()) {
            products.forEach(product ->
                    writer.print(csv(product.sku()) + ";" + csv(product.name()) + ";" + csv(product.category())
                            + ";" + product.stock() + ";" + product.alertThreshold() + "\r\n"));
        }
    }

    private String csv(String value) {
        String trimmed = value.stripLeading();
        if (value.startsWith("\t") || value.startsWith("\r") || value.startsWith("\n")
                || (!trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0)) {
            value = "'" + value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private Map<String, Object> productParameters(ProductInput input) {
        return Map.of("sku", input.sku().toUpperCase(Locale.ROOT), "name", input.name().strip(),
                "category", input.category().strip(), "threshold", input.alertThreshold());
    }
}
