package com.gridedge.exchange;

import com.gridedge.domain.Side;
import java.util.Objects;

/** Places a new limit order, e.g. BUY 10 MWh @ €49.80. */
public record NewOrderRequest(
        int traderId,
        long clientOrderId,
        int instrumentId,
        Side side,
        long priceTicks,
        long quantity) implements OrderRequest {

    public NewOrderRequest {
        Objects.requireNonNull(side, "side");
    }
}
