package com.dh.duckstore.store.lots;

import com.dh.duckstore.shared.error.DomainException;
import com.dh.duckstore.shared.error.ErrorCode;

public class InsufficientStockException extends DomainException {

    private static final long serialVersionUID = 1L;

    public InsufficientStockException(int requested, long available) {
        super(ErrorCode.INSUFFICIENT_STOCK,
                "Requested " + requested + " units but only " + available + " are in stock");
    }
}
