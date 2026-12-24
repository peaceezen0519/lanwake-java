package io.github.peaceezen0519.lanwake;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Runs whole commands. Packets go to this computer, so nothing on the network is woken up. */
class LanwakeTest {
    private static final String MAC = "00:1a:2b:3c:4d:5e";
    private static final String OTHER_MAC = "00:1a:2b:3c:4d:5f";

    private record Result(int exitCode, String out, String err) {}

    @TempDir Path dir;
    private Path file;

    @BeforeEach
    void setFile() {
        file = dir.resolve("config").resolve("devices");
    }

    private Result run(String... args) {
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();
        int exitCode =
                Lanwake.run(
                        args,
                        file,
                        new PrintStream(out, true, StandardCharsets.UTF_8),
                        new PrintStream(err, true, StandardCharsets.UTF_8));
        String newline = System.lineSeparator();
        return new Result(
                exitCode,
                out.toString(StandardCharsets.UTF_8).replace(newline, "\n"),
                err.toString(StandardCharsets.UTF_8).replace(newline, "\n"));
    }

    private static DatagramSocket receiver() throws IOException {
        DatagramSocket socket = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"));
        socket.setSoTimeout(5000);
        return socket;
    }

    private static byte[] receive(DatagramSocket socket) throws IOException {
        DatagramPacket packet = new DatagramPacket(new byte[200], 200);
        socket.receive(packet);
        return Arrays.copyOf(packet.getData(), packet.getLength());
    }

    private String[] wake(DatagramSocket socket, String... args) {
        return Stream.concat(
                        Stream.of(
                                "wake", "--broadcast=127.0.0.1", "--port=" + socket.getLocalPort()),
                        Stream.of(args))
                .toArray(String[]::new);
    }

    @Test
    void savesListsAndRemovesDevices() {
        assertEquals(new Result(0, "Saved nas (" + MAC + ")\n", ""), run("add", "nas", MAC));
        assertEquals(0, run("add", "gaming-pc", "001A.2B3C.4D5F").exitCode());
        assertEquals(
                new Result(0, "nas        " + MAC + "\ngaming-pc  " + OTHER_MAC + "\n", ""),
                run("list"));
        assertEquals(new Result(0, "Removed NAS\n", ""), run("remove", "NAS"));
        assertEquals(new Result(0, "gaming-pc  " + OTHER_MAC + "\n", ""), run("list"));
    }

    @Test
    void listExplainsHowToStart() {
        assertTrue(run("list").out().startsWith("No devices yet"));
        assertFalse(Files.exists(file));
    }

    @Test
    void doesNotReplaceADevice() {
        run("add", "nas", MAC);
        assertEquals(
                new Result(1, "", "lanwake: there already is a device called Nas\n"),
                run("add", "Nas", OTHER_MAC));
        assertTrue(run("list").out().contains(MAC));
    }

    @Test
    void keepsCommentsInTheFile() throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, "# Home\n\nnas\t" + MAC + "\npc " + OTHER_MAC + "\n");
        run("remove", "nas");
        run("add", "tv", MAC);
        assertEquals(
                List.of("# Home", "", "pc " + OTHER_MAC, "tv " + MAC), Files.readAllLines(file));
    }

    @Test
    void neverEmptiesTheOldFile() throws IOException {
        run("add", "nas", MAC);
        // A second name for the old file. It would change too if the file were written in place
        Path old = Files.createLink(dir.resolve("old"), file);
        run("add", "tv", OTHER_MAC);
        assertEquals(List.of("nas " + MAC), Files.readAllLines(old));
        assertEquals(List.of("nas " + MAC, "tv " + OTHER_MAC), Files.readAllLines(file));
        try (Stream<Path> files = Files.list(file.getParent())) {
            assertEquals(List.of(file), files.toList());
        }
    }

    @Test
    void keepsLinksAndPermissions() throws IOException {
        Path real = Files.writeString(dir.resolve("real"), "nas " + MAC + "\n");
        Files.setPosixFilePermissions(real, PosixFilePermissions.fromString("rw-r-----"));
        Files.createDirectories(file.getParent());
        Files.createSymbolicLink(file, real);
        run("add", "tv", OTHER_MAC);
        assertTrue(Files.isSymbolicLink(file));
        assertEquals(2, Files.readAllLines(real).size());
        assertEquals(
                "rw-r-----", PosixFilePermissions.toString(Files.getPosixFilePermissions(real)));
    }

    @Test
    void doesNotReplaceAWriteProtectedFile() throws IOException {
        run("add", "nas", MAC);
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("r--r--r--"));
        assertEquals(
                new Result(1, "", "lanwake: cannot write " + file + ": permission denied\n"),
                run("add", "tv", OTHER_MAC));
        assertEquals(List.of("nas " + MAC), Files.readAllLines(file));
    }

    @Test
    void ignoresAByteOrderMark() throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, "\uFEFFnas " + MAC + "\n");
        assertEquals(new Result(0, "nas  " + MAC + "\n", ""), run("list"));
        assertEquals(0, run("remove", "nas").exitCode());
        Files.writeString(file, "");
        assertEquals(0, run("list").exitCode());
    }

    @Test
    void saysWhyTheFileCannotBeRead() throws IOException {
        String problem = "lanwake: cannot read " + file + ": ";
        Files.createDirectories(file);
        assertEquals(new Result(1, "", problem + "Is a directory\n"), run("list"));
        Files.delete(file);
        Files.write(file, new byte[] {'#', (byte) 0xfc, '\n'});
        assertEquals(new Result(1, "", problem + "it is not UTF-8 text\n"), run("list"));
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("---------"));
        assertEquals(new Result(1, "", problem + "permission denied\n"), run("list"));
    }

    @Test
    void saysWhichLineOfTheFileIsWrong() throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, "nas " + MAC + "\npc\n");
        assertEquals(
                new Result(
                        1,
                        "",
                        "lanwake: " + file + ", line 2: expected a name and a MAC address\n"),
                run("list"));
    }

    @Test
    void wakesASavedDevice() throws IOException {
        run("add", "nas", MAC);
        try (DatagramSocket socket = receiver()) {
            assertEquals(
                    new Result(0, "Sent a wake-up packet for NAS to 127.0.0.1\n", ""),
                    run(wake(socket, "NAS")));
            for (int i = 0; i < 3; i++) {
                assertArrayEquals(MacAddress.parse(MAC).magicPacket(), receive(socket));
            }
        }
    }

    @Test
    void wakesSeveralAndAcceptsAnAddress() throws IOException {
        run("add", "nas", MAC);
        try (DatagramSocket socket = receiver()) {
            assertEquals(0, run(wake(socket, "nas", OTHER_MAC)).exitCode());
            for (String mac : List.of(MAC, MAC, MAC, OTHER_MAC, OTHER_MAC, OTHER_MAC)) {
                assertArrayEquals(MacAddress.parse(mac).magicPacket(), receive(socket));
            }
        }
    }

    @Test
    void anAddressWorksEvenIfTheFileIsWrong() throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, "pc\n");
        try (DatagramSocket socket = receiver()) {
            assertEquals(0, run(wake(socket, MAC)).exitCode());
            assertArrayEquals(MacAddress.parse(MAC).magicPacket(), receive(socket));
            assertTrue(run(wake(socket, "pc")).err().contains("line 1: expected a name"));
        }
    }

    @Test
    void sendsNothingIfAnyNameIsWrong() throws IOException {
        try (DatagramSocket socket = receiver()) {
            Result result = run(wake(socket, MAC, "nsa"));
            assertEquals(1, result.exitCode());
            assertTrue(result.err().contains("'nsa' is neither a saved device nor a MAC address"));
            socket.setSoTimeout(200);
            assertThrows(SocketTimeoutException.class, () -> receive(socket));
        }
    }

    @Test
    void waitsUntilTheDeviceAnswers() throws IOException {
        try (DatagramSocket socket = receiver();
                ServerSocket server = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))) {
            String host = "127.0.0.1:" + server.getLocalPort();
            Result result = run(wake(socket, MAC, "--wait-for", host));
            assertEquals(0, result.exitCode());
            assertTrue(result.out().endsWith(host + " is up\n"), result.out());
        }
    }

    @Test
    void givesUpIfTheDeviceDoesNotAnswer() throws IOException {
        int closedPort;
        try (ServerSocket server = new ServerSocket(0)) {
            closedPort = server.getLocalPort();
        }
        try (DatagramSocket socket = receiver()) {
            String host = "127.0.0.1:" + closedPort;
            Result result = run(wake(socket, MAC, "--wait-for", host, "--timeout", "1"));
            assertEquals(1, result.exitCode());
            assertEquals("lanwake: " + host + " did not answer within 1 seconds\n", result.err());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"list", "--help"})
    void reportsAFailureToWriteOutput(String command) {
        var full =
                new OutputStream() {
                    @Override
                    public void write(int b) throws IOException {
                        throw new IOException("No space left on device");
                    }
                };
        var err = new ByteArrayOutputStream();
        int exitCode =
                Lanwake.run(
                        new String[] {command},
                        file,
                        new PrintStream(full, false, StandardCharsets.UTF_8),
                        new PrintStream(err, true, StandardCharsets.UTF_8));
        assertEquals(1, exitCode);
        assertEquals(
                "lanwake: cannot write to standard output",
                err.toString(StandardCharsets.UTF_8).strip());
    }

    @Test
    void findsSomewhereToSendTo() throws IOException {
        assertFalse(Network.broadcastAddresses().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "nope",
                "wake",
                "wake 00:1a:2b:3c:4d:5e --port 0",
                "wake 00:1a:2b:3c:4d:5e --port 65536",
                "wake 00:1a:2b:3c:4d:5e --timeout 0",
                "wake 00:1a:2b:3c:4d:5e --wait-for nas",
                "wake 00:1a:2b:3c:4d:5e --wait-for :22",
                "wake 00:1a:2b:3c:4d:5e --wait-for nas:ssh",
                "add nas",
                "add nas 00:1a",
                "add #nas 00:1a:2b:3c:4d:5e",
                "add 001a2b3c4d5e 00:1a:2b:3c:4d:5e",
                "remove"
            })
    void rejectsWrongUsage(String args) {
        Result result = run(args.isEmpty() ? new String[0] : args.split(" "));
        assertEquals(2, result.exitCode(), result.err());
        assertTrue(result.err().contains("Usage: lanwake"), result.err());
        assertFalse(Files.exists(file));
    }
}
