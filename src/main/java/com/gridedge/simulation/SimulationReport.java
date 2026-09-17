package com.gridedge.simulation;

import com.gridedge.domain.Prices;
import com.gridedge.engine.EngineStats;
import com.gridedge.replay.StateChecksum;
import java.util.Locale;

/** Formats a simulation result as a plain-text report (same number format on every machine). */
public final class SimulationReport {

    private SimulationReport() {
    }

    public static String format(SimulationConfig config, SimulationResult result) {
        return format(config, result, "single-threaded");
    }

    /** @param mode how the run was executed, e.g. "single-threaded" or "pipeline" */
    public static String format(SimulationConfig config, SimulationResult result, String mode) {
        EngineStats stats = result.stats();
        StringBuilder out = new StringBuilder();
        out.append("GridEdge simulation\n");
        line(out, "mode", mode);
        line(out, "seed", String.valueOf(config.seed()));
        line(out, "order book", config.bookType().toString());
        line(out, "market events", f("%,d", stats.marketEvents()));
        line(out, "requests processed", f("%,d", stats.requests()));
        line(out, "trades", f("%,d", stats.trades()));
        line(out, "traded volume", f("%,d MWh", stats.tradedVolume()));
        line(out, "strategy orders", f("%,d (risk rejects: %,d)", stats.strategyOrders(), stats.riskRejects()));
        line(out, "market-data loss", f("%.4f%% of messages: %,d gaps, %,d snapshot recoveries",
                config.feedLossRate() * 100, stats.feedGaps(), stats.recoveries()));
        line(out, "net position", f("%+,d MWh", result.netPosition()));
        line(out, "realized PnL", "€" + Prices.format(result.realizedPnlCents()));
        line(out, "state checksum", StateChecksum.hex(result.checksum()));
        line(out, "elapsed", f("%.2f s (%,.0f events/s)", result.elapsedNanos() / 1e9, result.eventsPerSecond()));
        out.append('\n');
        out.append(f("%-24s %9s %13s %10s %10s %7s%n",
                "Instrument", "Position", "Realized PnL", "Best bid", "Best ask", "Orders"));
        for (InstrumentResult instrument : result.instruments()) {
            out.append(f("%-24s %+9d %13s %10s %10s %7d%n",
                    instrument.symbol(), instrument.position(), Prices.format(instrument.realizedPnlCents()),
                    Prices.format(instrument.bestBid()), Prices.format(instrument.bestAsk()),
                    instrument.restingOrders()));
        }
        return out.toString();
    }

    private static void line(StringBuilder out, String label, String value) {
        out.append(f("  %-20s %s%n", label, value));
    }

    private static String f(String format, Object... args) {
        return String.format(Locale.ROOT, format, args);
    }
}
