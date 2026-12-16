package com.dh.duckstore.warehouse.infra;

import com.dh.duckstore.warehouse.domain.Color;
import com.dh.duckstore.warehouse.domain.Duck;
import com.dh.duckstore.warehouse.domain.Size;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * All SQL for the duck table. Every write is a single statement, so it is atomic on its own
 * and needs no table locks; PostgreSQL's default READ COMMITTED isolation is enough.
 */
@Repository
public class DuckRepository {

    private static final String COLUMNS = "id, color, size, price, quantity, version";

    private static final RowMapper<Duck> DUCK = (rs, rowNum) -> new Duck(
            rs.getInt("id"),
            Color.valueOf(rs.getString("color")),
            Size.valueOf(rs.getString("size")),
            rs.getBigDecimal("price"),
            rs.getInt("quantity"),
            rs.getLong("version"));

    private final JdbcClient jdbc;

    public DuckRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Result of the merge-or-create statement. */
    public record UpsertResult(Duck duck, boolean created) {
    }

    /**
     * The merge rule as one atomic statement: create the lot, or add to the active lot with the same
     * color, size and price. Concurrent calls for the same lot serialise on the unique index and all
     * end in one row holding the sum. Returns empty only when the merged quantity would exceed the
     * INTEGER maximum; nothing is changed in that case.
     */
    public Optional<UpsertResult> mergeOrCreate(Color color, Size size, BigDecimal unitPrice, int quantity) {
        return jdbc.sql("""
                        INSERT INTO duck (color, size, price, quantity)
                        VALUES (:color, :size, :price, :quantity)
                        ON CONFLICT (color, size, price) WHERE NOT deleted
                        DO UPDATE SET quantity   = duck.quantity + EXCLUDED.quantity,
                                      version    = duck.version + 1,
                                      updated_at = now()
                        WHERE duck.quantity::bigint + EXCLUDED.quantity <= 2147483647
                        RETURNING id, color, size, price, quantity, version, (xmax = 0) AS created
                        """)
                .param("color", color.name())
                .param("size", size.name())
                .param("price", unitPrice)
                .param("quantity", quantity)
                .query((rs, rowNum) -> new UpsertResult(DUCK.mapRow(rs, rowNum), rs.getBoolean("created")))
                .optional();
    }

    public Optional<Duck> findActive(int id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM duck WHERE id = :id AND NOT deleted")
                .param("id", id)
                .query(DUCK)
                .optional();
    }

    public boolean existsIncludingDeleted(int id) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM duck WHERE id = :id)")
                .param("id", id)
                .query(Boolean.class)
                .single();
    }

    public List<Duck> listActive(boolean descending, int limit, long offset) {
        String order = descending ? "quantity DESC, id ASC" : "quantity ASC, id ASC";
        return jdbc.sql("SELECT " + COLUMNS + " FROM duck WHERE NOT deleted ORDER BY " + order
                        + " LIMIT :limit OFFSET :offset")
                .param("limit", limit)
                .param("offset", offset)
                .query(DUCK)
                .list();
    }

    public long countActive() {
        return jdbc.sql("SELECT count(*) FROM duck WHERE NOT deleted")
                .query(Long.class)
                .single();
    }

    /** Active lots for a quote, cheapest first. */
    public List<Duck> findActiveLots(Color color, Size size) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM duck WHERE color = :color AND size = :size AND NOT deleted"
                        + " ORDER BY price ASC, id ASC")
                .param("color", color.name())
                .param("size", size.name())
                .query(DUCK)
                .list();
    }

    /**
     * Optimistic update: changes the row only if it is still at {@code expectedVersion}.
     * Returns empty when the row is missing, deleted or at another version.
     * A price equal to another active lot's raises DuplicateKeyException from the unique index.
     */
    public Optional<Duck> updateIfVersion(int id, long expectedVersion, BigDecimal unitPrice, int quantity) {
        return jdbc.sql("""
                        UPDATE duck
                        SET price = :price, quantity = :quantity, version = version + 1, updated_at = now()
                        WHERE id = :id AND version = :version AND NOT deleted
                        RETURNING id, color, size, price, quantity, version
                        """)
                .param("id", id)
                .param("version", expectedVersion)
                .param("price", unitPrice)
                .param("quantity", quantity)
                .query(DUCK)
                .optional();
    }

    /** Unconditional update, used for {@code If-Match: *}. */
    public Optional<Duck> update(int id, BigDecimal unitPrice, int quantity) {
        return jdbc.sql("""
                        UPDATE duck
                        SET price = :price, quantity = :quantity, version = version + 1, updated_at = now()
                        WHERE id = :id AND NOT deleted
                        RETURNING id, color, size, price, quantity, version
                        """)
                .param("id", id)
                .param("price", unitPrice)
                .param("quantity", quantity)
                .query(DUCK)
                .optional();
    }

    /** Logical delete. Returns false if the row was already deleted or never existed. */
    public boolean softDelete(int id) {
        return jdbc.sql("""
                        UPDATE duck
                        SET deleted = TRUE, deleted_at = now(), version = version + 1, updated_at = now()
                        WHERE id = :id AND NOT deleted
                        """)
                .param("id", id)
                .update() == 1;
    }
}
