package com.gridedge.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class InstrumentTest {

    private static final LocalDateTime OCT_1_14_00 = LocalDateTime.of(2026, 10, 1, 14, 0);

    @Test
    void parsesAnHourlyContract() {
        Instrument instrument = Instrument.of(1, "DK1-2026-10-01-14:00");

        assertEquals(1, instrument.id());
        assertEquals(BiddingZone.DK1, instrument.zone());
        assertEquals(OCT_1_14_00, instrument.deliveryStart());
        assertEquals(ContractType.HOURLY, instrument.type());
        assertEquals(LocalDateTime.of(2026, 10, 1, 15, 0), instrument.deliveryEnd());
    }

    @Test
    void parsesAQuarterHourContract() {
        Instrument instrument = Instrument.of(2, "DE-2026-10-01-14:15-QH");

        assertEquals(BiddingZone.DE, instrument.zone());
        assertEquals(ContractType.QUARTER_HOURLY, instrument.type());
        assertEquals(LocalDateTime.of(2026, 10, 1, 14, 30), instrument.deliveryEnd());
    }

    @Test
    void symbolsRoundTrip() {
        for (String symbol : new String[] {"DK1-2026-10-01-14:00", "DK2-2026-12-31-23:00", "DE-2026-10-01-14:45-QH"}) {
            assertEquals(symbol, Instrument.of(7, symbol).symbol());
        }
        assertEquals("DK2-2026-10-01-14:00", Instrument.hourly(3, BiddingZone.DK2, OCT_1_14_00).symbol());
        assertEquals("DK2-2026-10-01-14:00-QH", Instrument.quarterHourly(3, BiddingZone.DK2, OCT_1_14_00).symbol());
    }

    @Test
    void deliveryMustStartOnAValidBoundary() {
        LocalDateTime quarterPast = LocalDateTime.of(2026, 10, 1, 14, 15);
        LocalDateTime tenPast = LocalDateTime.of(2026, 10, 1, 14, 10);

        assertThrows(IllegalArgumentException.class, () -> Instrument.hourly(1, BiddingZone.DK1, quarterPast));
        assertThrows(IllegalArgumentException.class, () -> Instrument.quarterHourly(1, BiddingZone.DK1, tenPast));
        assertEquals(quarterPast, Instrument.quarterHourly(1, BiddingZone.DK1, quarterPast).deliveryStart());
    }

    @Test
    void rejectsInvalidSymbols() {
        assertThrows(IllegalArgumentException.class, () -> Instrument.of(1, " "));
        assertThrows(IllegalArgumentException.class, () -> Instrument.of(1, "SE3-2026-10-01-14:00"));
        assertThrows(IllegalArgumentException.class, () -> Instrument.of(1, "DK1-2026-13-01-14:00"));
    }

    @Test
    void rejectsNonPositiveIds() {
        assertThrows(IllegalArgumentException.class, () -> Instrument.of(0, "DK1-2026-10-01-14:00"));
    }

    @Test
    void zonesUseTheirLocalTimeZone() {
        assertEquals(ZoneId.of("Europe/Copenhagen"), BiddingZone.DK1.timeZone());
        assertEquals(ZoneId.of("Europe/Berlin"), BiddingZone.DE.timeZone());
    }
}
