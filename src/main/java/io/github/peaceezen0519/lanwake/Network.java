package io.github.peaceezen0519.lanwake;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Sends packets, and waits for devices to answer. */
final class Network {
    /** Packets can get lost, and nobody confirms them. */
    private static final int COPIES = 3;

    private static final int ATTEMPT_MILLIS = 1000;

    private Network() {}

    /**
     * The broadcast addresses of all networks that this computer is in. The general address
     * 255.255.255.255 would only reach one of them.
     */
    static Set<InetAddress> broadcastAddresses() throws IOException {
        Set<InetAddress> addresses = new LinkedHashSet<>();
        for (NetworkInterface card : NetworkInterface.networkInterfaces().toList()) {
            if (card.isUp() && !card.isLoopback()) {
                card.getInterfaceAddresses().stream()
                        .map(InterfaceAddress::getBroadcast)
                        .filter(Objects::nonNull)
                        .forEach(addresses::add);
            }
        }
        return addresses.isEmpty()
                ? Set.of(InetAddress.getByAddress(new byte[] {-1, -1, -1, -1}))
                : addresses;
    }

    /**
     * Sends the data to each address.
     *
     * @return the addresses it could be sent to
     * @throws IOException if there are none
     */
    static List<InetAddress> send(byte[] data, Set<InetAddress> addresses, int port)
            throws IOException {
        IOException failure = new IOException("there is no address to send to");
        List<InetAddress> reached = new ArrayList<>();
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            for (InetAddress address : addresses) {
                try {
                    for (int i = 0; i < COPIES; i++) {
                        socket.send(new DatagramPacket(data, data.length, address, port));
                    }
                    reached.add(address);
                } catch (IOException e) {
                    // For example, a VPN that does not allow broadcasts. The others may work
                    failure =
                            new IOException(
                                    "cannot send to "
                                            + address.getHostAddress()
                                            + ": "
                                            + e.getMessage(),
                                    e);
                }
            }
        }
        if (reached.isEmpty()) {
            throw failure;
        }
        return reached;
    }

    /** Waits until a port accepts connections, and returns false if it doesn't in time. */
    static boolean waitFor(String host, int port, Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(host, port), ATTEMPT_MILLIS);
                return true;
            } catch (IOException e) {
                // Not awake yet
            }
            if (System.nanoTime() - deadline >= 0) {
                return false;
            }
            Thread.sleep(Math.min(500, Math.max(1, (deadline - System.nanoTime()) / 1_000_000)));
        }
    }
}
