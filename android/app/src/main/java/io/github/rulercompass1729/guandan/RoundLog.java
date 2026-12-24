package io.github.rulercompass1729.guandan;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** One file per practice round, kept on this device only; nothing here is sent anywhere. */
final class RoundLog {
    static final int KEEP = 300;
    private final File directory;

    RoundLog(File directory) {
        this.directory = directory;
    }

    File directory() {
        return directory;
    }

    private File file(String roundId) {
        return new File(directory, roundId.replaceAll("[^A-Za-z0-9_-]", "_") + ".json");
    }

    boolean has(String roundId) {
        return file(roundId).isFile();
    }

    /** Oldest first. */
    List<File> rounds() {
        List<File> found = new ArrayList<>();
        File[] files = directory.listFiles();
        if (files == null) return found;
        for (File file : files) {
            if (file.isFile() && file.getName().endsWith(".json")) found.add(file);
        }
        Collections.sort(found, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                int byTime = Long.compare(a.lastModified(), b.lastModified());
                if (byTime != 0) return byTime;
                return a.getName().compareTo(b.getName());
            }
        });
        return found;
    }

    int count() {
        return rounds().size();
    }

    /** Replaces an earlier save of the same round, then drops the oldest rounds beyond KEEP. */
    void save(String roundId, String json) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("无法创建牌局记录目录");
        File target = file(roundId);
        File temporary = new File(directory, target.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temporary)) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        if (!temporary.renameTo(target)) {
            temporary.delete();
            throw new IOException("牌局记录未能写入");
        }
        List<File> all = rounds();
        for (int i = 0; i < all.size() - KEEP; i++) all.get(i).delete();
        // A save cut short by the app being killed leaves its temporary file behind.
        File[] files = directory.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file.getName().endsWith(".tmp")) file.delete();
        }
    }

    /** Writes every round as one line, oldest first, and returns how many were written. */
    int export(OutputStream out) throws IOException {
        int written = 0;
        for (File file : rounds()) {
            String round = read(file).replace("\r", "").replace("\n", "").trim();
            if (round.isEmpty()) continue;
            out.write(round.getBytes(StandardCharsets.UTF_8));
            out.write('\n');
            written++;
        }
        out.flush();
        return written;
    }

    private static String read(File file) throws IOException {
        try (FileInputStream in = new FileInputStream(file); ByteArrayOutputStream data = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) data.write(buffer, 0, count);
            return new String(data.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
