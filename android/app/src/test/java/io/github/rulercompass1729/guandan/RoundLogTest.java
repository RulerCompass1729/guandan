package io.github.rulercompass1729.guandan;

import static org.junit.Assert.*;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;

public class RoundLogTest {
    private static File temporary() throws Exception {
        return Files.createTempDirectory("round-log").toFile();
    }
    private static String exported(RoundLog log) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        log.export(out);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
    @Test public void savedRoundsExportOldestFirstOnePerLine() throws Exception {
        File directory = new File(temporary(), "rounds");
        RoundLog log = new RoundLog(directory);
        assertEquals(0, log.count());
        assertEquals("", exported(log));
        log.save("practice-1-aa", "{\"round\":1,\"note\":\"第一副\"}");
        log.save("practice-2-bb", "{\"round\":2}");
        assertTrue(new File(directory, "practice-1-aa.json").setLastModified(1_000_000L));
        assertTrue(new File(directory, "practice-2-bb.json").setLastModified(2_000_000L));
        assertTrue(log.has("practice-1-aa"));
        assertFalse(log.has("practice-3-cc"));
        assertEquals(2, log.count());
        assertEquals("{\"round\":1,\"note\":\"第一副\"}\n{\"round\":2}\n", exported(log));
    }
    @Test public void savingTheSameRoundAgainReplacesItAndLeavesNoTemporaryFile() throws Exception {
        File directory = temporary();
        RoundLog log = new RoundLog(directory);
        log.save("practice-1-aa", "{\"result\":null}");
        log.save("practice-1-aa", "{\"result\":1}");
        assertEquals(1, log.count());
        assertEquals("{\"result\":1}\n", exported(log));
        assertArrayEquals(new String[] { "practice-1-aa.json" }, directory.list());
    }
    @Test public void aTemporaryFileLeftByAnInterruptedSaveIsRemovedAndNeverExported() throws Exception {
        File directory = temporary();
        Files.write(new File(directory, "practice-0-zz.json.tmp").toPath(), "{\"half".getBytes(StandardCharsets.UTF_8));
        RoundLog log = new RoundLog(directory);
        assertEquals(0, log.count());
        assertEquals("", exported(log));
        log.save("practice-1-aa", "{\"result\":1}");
        assertArrayEquals(new String[] { "practice-1-aa.json" }, directory.list());
    }
    @Test public void aRoundIdCannotEscapeTheLogDirectory() throws Exception {
        File parent = temporary();
        File directory = new File(parent, "rounds");
        RoundLog log = new RoundLog(directory);
        log.save("../../escape/x", "{}");
        assertArrayEquals(new String[] { "rounds" }, parent.list());
        assertTrue(log.has("../../escape/x"));
        assertArrayEquals(new String[] { "______escape_x.json" }, directory.list());
    }
    @Test public void onlyTheNewestRoundsAreKept() throws Exception {
        File directory = temporary();
        RoundLog log = new RoundLog(directory);
        for (int i = 0; i < RoundLog.KEEP + 3; i++) {
            String id = String.format("practice-%04d", i);
            log.save(id, "{\"i\":" + i + "}");
            assertTrue(new File(directory, id + ".json").setLastModified(1_000_000L + i * 1000L));
        }
        log.save("practice-last", "{\"i\":\"last\"}");
        assertEquals(RoundLog.KEEP, log.count());
        assertFalse(log.has("practice-0000"));
        assertFalse(log.has("practice-0003"));
        assertTrue(log.has("practice-0004"));
        assertTrue(log.has("practice-last"));
    }
}
