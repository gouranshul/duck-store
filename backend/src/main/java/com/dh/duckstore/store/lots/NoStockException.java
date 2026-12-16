package com.dh.duckstore.store.lots;

import com.dh.duckstore.shared.error.DomainException;
import com.dh.duckstore.shared.error.ErrorCode;

public class NoStockException extends DomainException {

    private static final long serialVersionUID = 1L;

    public NoStockException() {
        super(ErrorCode.NO_STOCK, "No active stock for this color and size");
    }
}
