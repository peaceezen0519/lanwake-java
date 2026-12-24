package io.github.peaceezen0519.lanwake;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The saved devices. The file has a line for each, with the name and the address. Blank lines and
 * lines that start with # are kept, so the file can also be edited by hand.
 */
final class DeviceFile {
    /** Invisible. Some Windows editors put it at the start of a file. */
    private static final String BYTE_ORDER_MARK = "\uFEFF";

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
            List<String> lines = Files.readAllLines(path);
            if (!lines.isEmpty() && lines.getFirst().startsWith(BYTE_ORDER_MARK)) {
                lines.set(0, lines.getFirst().substring(1));
            }
            return lines;
        } catch (NoSuchFileException e) {
            return List.of();
        } catch (CharacterCodingException e) {
            throw new IOException("cannot read " + path + ": it is not UTF-8 text", e);
        } catch (IOException e) {
            throw new IOException("cannot read " + path + ": " + reason(e), e);
        }
    }

    private void write(List<String> lines) throws IOException {
        try {
            replace(lines);
        } catch (IOException e) {
            throw new IOException("cannot write " + path + ": " + reason(e), e);
        }
    }

    /** Java gives only the path as the message of some exceptions. */
    private static String reason(IOException e) {
        if (e instanceof AccessDeniedException) {
            return "permission denied";
        }
        return e instanceof FileSystemException f && f.getReason() != null
                ? f.getReason()
                : e.getMessage();
    }

    /** Replaces the file only when the new one is complete, so that a failure cannot empty it. */
    private void replace(List<String> lines) throws IOException {
        boolean exists = Files.exists(path);
        // The file can be a link to one that is kept somewhere else
        Path target = exists ? path.toRealPath() : path.toAbsolutePath();
        if (exists && !Files.isWritable(target)) {
            throw new AccessDeniedException(target.toString());
        }
        Path folder = target.getParent();
        if (!Files.isDirectory(folder)) {
            Files.createDirectories(folder);
        }
        Path complete = Files.createTempFile(folder, "devices", ".tmp");
        try {
            Files.write(complete, lines);
            if (exists && Files.getFileStore(target).supportsFileAttributeView("posix")) {
                Files.setPosixFilePermissions(complete, Files.getPosixFilePermissions(target));
            }
            Files.move(complete, target, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(complete);
        }
    }
}
