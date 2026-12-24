package io.github.peaceezen0519.lanwake;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The saved devices. The file has a line for each, with the name and the address. Blank lines and
 * lines that start with # are kept, so the file can also be edited by hand.
 */
final class DeviceFile {
    private final Path path;

    DeviceFile(Path path) {
        this.path = path;
    }

    List<Device> list() throws IOException {
        List<Device> devices = new ArrayList<>();
        List<String> lines = lines();
        for (int i = 0; i < lines.size(); i++) {
            Optional<Device> device = parse(lines.get(i), i + 1);
            device.ifPresent(devices::add);
        }
        return devices;
    }

    /** Finds a device by its name, in upper or lower case. */
    Optional<Device> find(String name) throws IOException {
        return list().stream().filter(d -> d.name().equalsIgnoreCase(name)).findFirst();
    }

    /** Returns false, and changes nothing, if the name is taken. */
    boolean add(Device device) throws IOException {
        if (find(device.name()).isPresent()) {
            return false;
        }
        List<String> lines = new ArrayList<>(lines());
        lines.add(device.name() + " " + device.mac().text());
        write(lines);
        return true;
    }

    /** Returns false if there is no such device. */
    boolean remove(String name) throws IOException {
        List<String> kept = new ArrayList<>();
        List<String> lines = lines();
        for (int i = 0; i < lines.size(); i++) {
            Optional<Device> device = parse(lines.get(i), i + 1);
            if (device.isEmpty() || !device.get().name().equalsIgnoreCase(name)) {
                kept.add(lines.get(i));
            }
        }
        if (kept.size() == lines.size()) {
            return false;
        }
        write(kept);
        return true;
    }

    private Optional<Device> parse(String line, int number) throws IOException {
        String text = line.strip();
        if (text.isEmpty() || text.startsWith("#")) {
            return Optional.empty();
        }
        String[] parts = text.split("\\s+");
        try {
            if (parts.length != 2) {
                throw new IllegalArgumentException("expected a name and a MAC address");
            }
            return Optional.of(new Device(parts[0], MacAddress.parse(parts[1])));
        } catch (IllegalArgumentException e) {
            throw new IOException(path + ", line " + number + ": " + e.getMessage(), e);
        }
    }

    private List<String> lines() throws IOException {
        try {
            return Files.readAllLines(path);
        } catch (NoSuchFileException e) {
            return List.of();
        }
    }

    private void write(List<String> lines) throws IOException {
        Path folder = path.toAbsolutePath().getParent();
        if (folder != null && !Files.isDirectory(folder)) {
            Files.createDirectories(folder);
        }
        Files.write(path, lines);
    }
}
