package io.github.peaceezen0519.lanwake;

import java.io.IOException;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/** The command line. */
@Command(
        name = "lanwake",
        version = "lanwake 0.1.0",
        mixinStandardHelpOptions = true,
        synopsisSubcommandLabel = "COMMAND",
        description = "Wakes up computers on the local network with Wake-on-LAN.",
        exitCodeListHeading = "%nExit codes:%n",
        exitCodeList = {
            "0:done",
            "1:something went wrong, or the device did not answer in time",
            "2:wrong usage"
        })
final class Lanwake implements Runnable {
    private static final int OK = 0;
    private static final int FAILED = 1;

    @Option(
            names = "--devices",
            paramLabel = "FILE",
            description = "where the devices are saved (default: ${DEFAULT-VALUE})")
    private Path file;

    @Spec private CommandSpec spec;

    private final PrintStream out;
    private final PrintStream err;

    private Lanwake(Path file, PrintStream out, PrintStream err) {
        this.file = file;
        this.out = out;
        this.err = err;
    }

    public static void main(String[] args) {
        System.exit(run(args, defaultFile(), System.out, System.err));
    }

    private static Path defaultFile() {
        String config = System.getenv("XDG_CONFIG_HOME");
        Path folder =
                config == null || config.isEmpty()
                        ? Path.of(System.getProperty("user.home"), ".config")
                        : Path.of(config);
        return folder.resolve("lanwake").resolve("devices");
    }

    static int run(String[] args, Path defaultFile, PrintStream out, PrintStream err) {
        int exitCode = execute(args, defaultFile, out, err);
        // PrintStream does not throw exceptions, it only remembers that there was an error
        if (out.checkError()) {
            err.println("lanwake: cannot write to standard output");
            return FAILED;
        }
        return exitCode;
    }

    private static int execute(
            String[] args, Path defaultFile, PrintStream out, PrintStream err) {
        return new CommandLine(new Lanwake(defaultFile, out, err))
                .setOut(new PrintWriter(out, true))
                .setErr(new PrintWriter(err, true))
                .setExecutionExceptionHandler(
                        (e, command, result) -> {
                            if (!(e instanceof IOException)) {
                                throw e;
                            }
                            err.println("lanwake: " + e.getMessage());
                            return FAILED;
                        })
                .execute(args);
    }

    @Override
    public void run() {
        throw new ParameterException(spec.commandLine(), "Missing command");
    }

    @Command(
            name = "wake",
            mixinStandardHelpOptions = true,
            description = "Wakes up one or more devices.")
    int wake(
            @Parameters(
                            arity = "1..*",
                            paramLabel = "DEVICE",
                            description = "name of a saved device, or a MAC address")
                    List<String> names,
            @Option(
                            names = "--broadcast",
                            paramLabel = "ADDRESS",
                            description =
                                    "where to send the packet (default: the broadcast address of"
                                            + " every network this computer is in)")
                    InetAddress broadcast,
            @Option(
                            names = "--port",
                            defaultValue = "9",
                            description = "UDP port to send to (default: ${DEFAULT-VALUE})")
                    int port,
            @Option(
                            names = "--wait-for",
                            paramLabel = "HOST:PORT",
                            description = "wait until this port accepts connections, such as nas:22")
                    String waitFor,
            @Option(
                            names = "--timeout",
                            paramLabel = "SECONDS",
                            defaultValue = "120",
                            description = "how long to wait (default: ${DEFAULT-VALUE})")
                    int timeout)
            throws IOException, InterruptedException {
        checkPort("--port", port);
        if (timeout < 1) {
            throw wrongUsage("--timeout must be at least 1");
        }
        String host = null;
        int hostPort = 0;
        if (waitFor != null) {
            int colon = waitFor.lastIndexOf(':');
            try {
                host = waitFor.substring(0, Math.max(0, colon));
                hostPort = Integer.parseInt(waitFor.substring(colon + 1));
            } catch (NumberFormatException e) {
                host = "";
            }
            if (host.isEmpty()) {
                throw wrongUsage("--wait-for must be a host and a port, such as nas:22");
            }
            checkPort("--wait-for", hostPort);
        }

        // All of them first, so that a wrong name does not wake only half of the devices
        List<MacAddress> addresses = new ArrayList<>();
        DeviceFile saved = new DeviceFile(file);
        for (String name : names) {
            // An address first, so that it works without a readable file. No device is called that
            if (MacAddress.isValid(name)) {
                addresses.add(MacAddress.parse(name));
                continue;
            }
            Device device =
                    saved.find(name)
                            .orElseThrow(
                                    () ->
                                            new IOException(
                                                    "'"
                                                            + name
                                                            + "' is neither a saved device nor a MAC"
                                                            + " address. See 'lanwake list'"));
            addresses.add(device.mac());
        }

        Set<InetAddress> targets =
                broadcast == null ? Network.broadcastAddresses() : Set.of(broadcast);
        for (int i = 0; i < names.size(); i++) {
            List<InetAddress> reached =
                    Network.send(addresses.get(i).magicPacket(), targets, port);
            out.println(
                    "Sent a wake-up packet for "
                            + names.get(i)
                            + " to "
                            + reached.stream()
                                    .map(InetAddress::getHostAddress)
                                    .collect(Collectors.joining(", ")));
        }
        if (host == null) {
            return OK;
        }
        if (Network.waitFor(host, hostPort, Duration.ofSeconds(timeout))) {
            out.println(waitFor + " is up");
            return OK;
        }
        err.println("lanwake: " + waitFor + " did not answer within " + timeout + " seconds");
        return FAILED;
    }

    @Command(name = "add", mixinStandardHelpOptions = true, description = "Saves a device.")
    int add(
            @Parameters(paramLabel = "NAME", description = "name to call it by") String name,
            @Parameters(paramLabel = "MAC", description = "its MAC address") String mac)
            throws IOException {
        Device device;
        try {
            device = new Device(name, MacAddress.parse(mac));
        } catch (IllegalArgumentException e) {
            throw wrongUsage(e.getMessage());
        }
        if (!new DeviceFile(file).add(device)) {
            throw new IOException("there already is a device called " + name);
        }
        out.println("Saved " + device.name() + " (" + device.mac().text() + ")");
        return OK;
    }

    @Command(name = "remove", mixinStandardHelpOptions = true, description = "Forgets a device.")
    int remove(@Parameters(paramLabel = "NAME") String name) throws IOException {
        if (!new DeviceFile(file).remove(name)) {
            throw new IOException("there is no device called " + name);
        }
        out.println("Removed " + name);
        return OK;
    }

    @Command(name = "list", mixinStandardHelpOptions = true, description = "Shows saved devices.")
    int list() throws IOException {
        List<Device> devices = new DeviceFile(file).list();
        if (devices.isEmpty()) {
            out.println("No devices yet. Save one with: lanwake add NAME MAC");
        }
        int width = devices.stream().mapToInt(d -> d.name().length()).max().orElse(0);
        for (Device device : devices) {
            out.println(
                    device.name()
                            + " ".repeat(width - device.name().length() + 2)
                            + device.mac().text());
        }
        return OK;
    }

    private void checkPort(String option, int port) {
        if (port < 1 || port > 65_535) {
            throw wrongUsage(option + ": the port must be between 1 and 65535");
        }
    }

    private ParameterException wrongUsage(String message) {
        return new ParameterException(spec.commandLine(), message);
    }
}
