package com.gridedge;

import com.gridedge.book.BookType;
import com.gridedge.concurrent.BlockingMessageQueue;
import com.gridedge.concurrent.PipelinedSimulation;
import com.gridedge.engine.TradingEngine;
import com.gridedge.replay.EventJournal;
import com.gridedge.replay.EventRecorder;
import com.gridedge.replay.RecordedEvent;
import com.gridedge.replay.ReplayEngine;
import com.gridedge.replay.ReplayResult;
import com.gridedge.replay.StateChecksum;
import com.gridedge.simulation.Simulation;
import com.gridedge.simulation.SimulationConfig;
import com.gridedge.simulation.SimulationReport;
import com.gridedge.simulation.SimulationResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Command-line entry point: runs a deterministic simulation and prints the result.
 *
 * <pre>
 *   ./gradlew run --args="--events 1000000 --seed 42 --book price-ladder"
 *   ./gradlew run --args="--events 1000000 --journal build/run.journal"
 *   ./gradlew run --args="--events 1000000 --loss 0.0001"
 *   ./gradlew run --args="--events 1000000 --mode pipeline"
 * </pre>
 * Modes: {@code single} runs everything on the main thread; {@code pipeline} generates market
 * events on one thread and runs the trading engine on another.
 * With {@code --journal} the run is recorded, written to a binary journal, read back and replayed,
 * and the replay's state checksum is compared with the live run.
 */
public final class GridEdgeApp {

    private static final int QUEUE_CAPACITY = 16_384;

    private GridEdgeApp() {
    }

    public static void main(String[] args) throws IOException {
        CommandLine options = CommandLine.parse(args);
        long events = options.getLong("events", 1_000_000);
        long seed = options.getLong("seed", 42);
        // Locale.ROOT: in a Turkish locale "price".toUpperCase() would give "PRİCE".
        String book = options.getString("book", "tree-map").toUpperCase(Locale.ROOT).replace('-', '_');
        BookType bookType = BookType.valueOf(book);

        double loss = Double.parseDouble(options.getString("loss", "0"));

        SimulationConfig config = SimulationConfig.defaults(seed, events).withBookType(bookType).withFeedLossRate(loss);
        String mode = options.getString("mode", "single");
        String journal = options.getString("journal", null);
        EventRecorder recorder = journal == null ? null : new EventRecorder();
        SimulationResult result = switch (mode) {
            case "single" -> Simulation.run(config, recorder);
            case "pipeline" -> PipelinedSimulation.run(config, new BlockingMessageQueue<>(QUEUE_CAPACITY));
            default -> throw new IllegalArgumentException("unknown mode: " + mode);
        };
        System.out.print(SimulationReport.format(config, result, mode));
        if (recorder != null) {
            verifyReplay(config, result, recorder, Path.of(journal));
        }
    }

    /** Writes the recording to disk, reads it back and replays it into a fresh exchange. */
    private static void verifyReplay(SimulationConfig config, SimulationResult live, EventRecorder recorder,
                                     Path file) throws IOException {
        EventJournal.write(file, recorder.events());
        List<RecordedEvent> fromDisk = EventJournal.read(file);
        ReplayResult replay = ReplayEngine.replay(fromDisk, config.engineConfig().instruments(),
                config.bookType()::create, TradingEngine.STRATEGY_TRADER_ID);

        System.out.println();
        System.out.printf(Locale.ROOT, "Journal %s: %,d events, %,d bytes%n", file, fromDisk.size(), Files.size(file));
        System.out.printf(Locale.ROOT, "Replay: %,d requests, %,d trades, feed %s, checksum %s (%s)%n",
                replay.requests(), replay.trades(),
                replay.feedMatches() ? "identical" : replay.feedMismatches() + " mismatches",
                StateChecksum.hex(replay.checksum()),
                replay.checksum() == live.checksum() ? "matches the live run" : "DIFFERS from the live run");
    }
}
