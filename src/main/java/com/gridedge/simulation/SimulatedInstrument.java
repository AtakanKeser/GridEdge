package com.gridedge.simulation;

import com.gridedge.domain.Instrument;
import java.util.Objects;

/** An instrument in the simulation and the price its reference price starts from. */
public record SimulatedInstrument(Instrument instrument, long startPriceTicks) {

    public SimulatedInstrument {
        Objects.requireNonNull(instrument, "instrument");
    }
}
