package com.dh.duckstore.warehouse;

import com.dh.duckstore.warehouse.domain.Duck;
import com.dh.duckstore.warehouse.domain.Size;
import com.dh.duckstore.warehouse.domain.Color;

import java.util.List;
import java.util.Optional;

/**
 * The only way other modules read warehouse stock. The store module depends on this interface,
 * never on warehouse internals (enforced by ArchitectureTest).
 */
public interface DuckCatalog {

    /** Active lots of one color and size, cheapest first. */
    List<Duck> activeLots(Color color, Size size);

    Optional<Duck> activeDuck(int id);
}
