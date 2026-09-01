package com.gridedge;

import com.gridedge.simulation.Simulation;
import com.gridedge.simulation.SimulationConfig;
import com.gridedge.simulation.SimulationReport;
import com.gridedge.simulation.SimulationResult;

/**
 * Command-line entry point: runs a deterministic simulation and prints the result.
 *
 * <pre>
 *   ./gradlew run --args="--events 1000000 --seed 42"
 * </pre>
 */
public final class GridEdgeApp {

    private GridEdgeApp() {
    }

    public static void main(String[] args) {
        CommandLine options = CommandLine.parse(args);
        long events = options.getLong("events", 1_000_000);
        long seed = options.getLong("seed", 42);

        SimulationConfig config = SimulationConfig.defaults(seed, events);
        SimulationResult result = Simulation.run(config);
        System.out.print(SimulationReport.format(config, result));
    }
}
