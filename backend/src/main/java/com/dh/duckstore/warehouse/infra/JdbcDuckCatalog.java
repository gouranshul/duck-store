package com.dh.duckstore.warehouse.infra;

import com.dh.duckstore.warehouse.DuckCatalog;
import com.dh.duckstore.warehouse.domain.Color;
import com.dh.duckstore.warehouse.domain.Duck;
import com.dh.duckstore.warehouse.domain.Size;
import org.springframework.stereotype.Component;

import java.util.List;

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
}
