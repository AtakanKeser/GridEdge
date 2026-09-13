package com.gridedge.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gridedge.engine.TradingEngine;
import com.gridedge.simulation.MarketEventGenerator;
import com.gridedge.simulation.SimulationConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EventJournalTest {

    @TempDir
    Path directory;

    @Test
    void aRecordedRunSurvivesTheJournalAndReplaysToTheSameChecksum() throws IOException {
        SimulationConfig config = SimulationConfig.defaults(99, 10_000);
        TradingEngine engine = new TradingEngine(config.engineConfig());
        EventRecorder recorder = new EventRecorder();
        engine.recordTo(recorder);
        MarketEventGenerator generator = new MarketEventGenerator(config.seed(), config.instruments(), config.participants());
        for (int i = 0; i < config.events(); i++) {
            engine.onMarketEvent(generator.next());
        }
        Path file = directory.resolve("run.journal");

        EventJournal.write(file, recorder.events());
        List<RecordedEvent> fromDisk = EventJournal.read(file);

        assertEquals(recorder.events(), fromDisk);
        assertEquals((long) recorder.size() * EventJournal.FRAME_SIZE, Files.size(file));
        ReplayResult replay = ReplayEngine.replay(fromDisk, config.engineConfig().instruments(),
                config.bookType()::create, TradingEngine.STRATEGY_TRADER_ID);
        assertEquals(engine.checksum(), replay.checksum());
        assertTrue(replay.feedMatches());
    }

    @Test
    void refusesATruncatedFile() throws IOException {
        Path file = directory.resolve("broken.journal");
        Files.write(file, new byte[EventJournal.FRAME_SIZE + 10]);

        assertThrows(IOException.class, () -> EventJournal.read(file));
    }

    @Test
    void anEmptyRecordingIsAnEmptyFile() throws IOException {
        Path file = directory.resolve("empty.journal");

        EventJournal.write(file, List.of());

        assertEquals(0, Files.size(file));
        assertTrue(EventJournal.read(file).isEmpty());
    }
}
