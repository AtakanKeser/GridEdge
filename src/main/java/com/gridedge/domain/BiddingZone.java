package com.gridedge.domain;

import java.time.ZoneId;

/**
 * European bidding zones supported by the simulator: areas with a single power price.
 * Delivery periods are quoted in the local time of the zone.
 */
public enum BiddingZone {
    DK1("Denmark West", ZoneId.of("Europe/Copenhagen")),
    DK2("Denmark East", ZoneId.of("Europe/Copenhagen")),
    DE("Germany-Luxembourg", ZoneId.of("Europe/Berlin"));

    private final String description;
    private final ZoneId timeZone;

    BiddingZone(String description, ZoneId timeZone) {
        this.description = description;
        this.timeZone = timeZone;
    }

    public String description() {
        return description;
    }

    public ZoneId timeZone() {
        return timeZone;
    }
}
