package com.gridedge;

import com.gridedge.book.BookType;
import com.gridedge.simulation.Simulation;
import com.gridedge.simulation.SimulationConfig;
import com.gridedge.simulation.SimulationReport;
import com.gridedge.simulation.SimulationResult;
import java.util.Locale;

/**
 * Command-line entry point: runs a deterministic simulation and prints the result.
 *
 * <pre>
 *   ./gradlew run --args="--events 1000000 --seed 42 --book price-ladder"
 * </pre>
 */
public final class GridEdgeApp {

    private GridEdgeApp() {
    }

    public static void main(String[] args) {
        CommandLine options = CommandLine.parse(args);
        long events = options.getLong("events", 1_000_000);
        long seed = options.getLong("seed", 42);
        // Locale.ROOT: in a Turkish locale "price".toUpperCase() would give "PRİCE".
        String book = options.getString("book", "tree-map").toUpperCase(Locale.ROOT).replace('-', '_');
        BookType bookType = BookType.valueOf(book);

        SimulationConfig config = SimulationConfig.defaults(seed, events).withBookType(bookType);
        SimulationResult result = Simulation.run(config);
        System.out.print(SimulationReport.format(config, result));
    }
}
