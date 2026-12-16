package com.dh.duckstore.warehouse.infra;

import com.dh.duckstore.warehouse.DuckCatalog;
import com.dh.duckstore.warehouse.domain.Color;
import com.dh.duckstore.warehouse.domain.Duck;
import com.dh.duckstore.warehouse.domain.Size;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
class JdbcDuckCatalog implements DuckCatalog {

    private final DuckRepository ducks;

    JdbcDuckCatalog(DuckRepository ducks) {
        this.ducks = ducks;
    }

    @Override
    public List<Duck> activeLots(Color color, Size size) {
        return ducks.findActiveLots(color, size);
    }

    @Override
    public Optional<Duck> activeDuck(int id) {
        return ducks.findActive(id);
    }
}
