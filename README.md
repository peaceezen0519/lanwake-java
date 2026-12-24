# lanwake

[![Tests](https://github.com/peaceezen0519/lanwake-java/actions/workflows/ci.yml/badge.svg)](https://github.com/peaceezen0519/lanwake-java/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/peaceezen0519/lanwake-java)](https://github.com/peaceezen0519/lanwake-java/releases/latest)
[![Licence: MIT](https://img.shields.io/badge/licence-MIT-blue)](LICENSE)

Wakes up computers on your network from the command line, with Wake-on-LAN.

```
$ lanwake add nas 00:1a:2b:3c:4d:5e
Saved nas (00:1a:2b:3c:4d:5e)

$ lanwake wake nas --wait-for nas.local:22
Sent a wake-up packet for nas to 192.168.1.255
nas.local:22 is up
```

Inspired by [wol](https://github.com/Trugamr/wol) by Trugamr, a tool in Go that also has a
web interface. lanwake is written from scratch in Java.

## Download

Get [lanwake.jar](https://github.com/peaceezen0519/lanwake-java/releases/latest/download/lanwake.jar)
from the latest release. It needs Java 21 or later, and nothing else. To type `lanwake` as
above, add an alias to your shell:

```
alias lanwake='java -jar /path/to/lanwake.jar'
```

## Build it yourself

Needs a JDK, version 21 or later. Maven is downloaded by the wrapper.

```
./mvnw package
```

This runs the tests and makes `target/lanwake.jar`, which runs on its own.

## Use

| Command | Effect |
|---|---|
| `lanwake add NAME MAC` | Save a device |
| `lanwake list` | Show the saved devices |
| `lanwake remove NAME` | Forget a device |
| `lanwake wake DEVICE...` | Wake up devices, by name or MAC address |

`wake` has these options:

| Option | Effect |
|---|---|
| `--wait-for HOST:PORT` | Wait until this port accepts connections |
| `--timeout SECONDS` | How long to wait for that (default 120) |
| `--broadcast ADDRESS` | Send only to this address |
| `--port PORT` | UDP port to send to (default 9) |

The exit code is 0 if it worked, 1 if something went wrong or the device did not answer in
time, and 2 for wrong usage.

Devices are saved in `~/.config/lanwake/devices`, or in the file given with `--devices`
before the command. It is a text file with a name and an address on each line, and can be
edited by hand.

## If a device does not wake up

- Wake-on-LAN must be turned on in its BIOS or UEFI, and often in the operating system too.
- Most computers can only be woken through a network cable, not over Wi-Fi.
- The packet normally stays in the local network, so both must be in the same one.

Nothing confirms that a packet arrived. Only `--wait-for` tells you that a device is up.

## How it works

The packet is six bytes of `ff` and then the MAC address 16 times. A sleeping network card
looks for that pattern. lanwake sends it three times, as packets can get lost, and to every
network the computer is in.

- `MacAddress` reads addresses and makes the packet.
- `DeviceFile` saves the devices.
- `Network` sends packets and waits for answers.
- `Lanwake` handles the commands.

## Licence

MIT. See [LICENSE](LICENSE).
