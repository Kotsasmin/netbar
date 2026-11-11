# NetBar

A Paper server plugin that shows live, kernel-level TCP stats for your own connection in the action bar, in the same layout as the network bar seen on archivePedro's DonutSMP streams, with every field read from the Linux kernel instead of estimated.

```
RTT 96.3±3.6ms | MSS jumbo (8948/8948 adv:8948) | CC bbr v1 | CWND 13.0 MB | Buf S:8.0 MB R:8.0 MB | Open | ~138197 KB/s | Alloc 565.8 MB/s | CPU 7.6% | ⚠ sndbuf cap | fly:2.0
```

This repository used to hold SocketGuard, a client-side Fabric mod. It is now a server plugin: players install nothing, and the plugin can see server-side values a client never can (send buffer, congestion window, congestion-control algorithm, server CPU and allocation).

## Compatibility

| | Supported |
|---|---|
| Server | **Paper 1.21 – 26.3** and Paper forks such as Purpur. Played and tested on Paper 26.3 build 248. |
| Not supported | Spigot/CraftBukkit (no Adventure action-bar API), Folia (different scheduler), proxies (Velocity/Bungee) |
| Java | 21 or newer: whatever your Paper version requires (26.x needs 25+) |
| OS | **Linux** with Paper's native epoll transport (the default on Linux). On Windows or macOS there is no kernel `tcp_info`, so the bar shows an error. |
| Kernel | Any modern Linux. `⚠ sndbuf cap` from the kernel needs 4.10+; older kernels fall back to the CWND > buffer rule. |

## Commands and permissions

| Command | What it does |
|---|---|
| `/netbar toggle` | Turn the bar on or off for yourself. Off by default. Your choice is saved in `plugins/NetBar/toggles.yml` and kept across restarts. |
| `/netbar help` (also `hint`, `?`) | Explain every field on the bar. |
| `/netbar status` | Show which reader is in use, the system's default congestion control, and your socket's local and remote address. |

Permission `netbar.use` (default: op) controls both the command and seeing the bar. If an admin loses the permission, their bar stops.

## What each field means and where it comes from

Every network field comes from `getsockopt(TCP_INFO)` on the player's own socket, read through JNA (which ships inside the Minecraft server jar), at the offsets of Linux `struct tcp_info`.

The bar is rebuilt and sent **every server tick (20 times a second)**, so every value is live. Network fields are read fresh from the kernel each tick. Alloc and CPU are sampled each tick as a rolling 1-second rate, so they move every tick without single-tick noise. Speed is the distance moved since the previous tick × 20.

| Field | Meaning | Source |
|---|---|---|
| `RTT a±b ms` | Kernel's smoothed round-trip time, ± variation. Green < 30 ms, yellow < 80 ms, red above. Includes delayed-ACK time, so it can be higher than a plain ping. | `tcpi_rtt`, `tcpi_rttvar` |
| `MSS jumbo/normal (S/R adv:A)` | Largest TCP payload per packet: what we send / kernel's estimate of what the other side sends / what we announced. `jumbo` when the send MSS is above 1460. | `tcpi_snd_mss`, `tcpi_rcv_mss`, `tcpi_advmss` |
| `CC` | Congestion-control algorithm this socket is actually using. `bbr v1` = mainline Linux BBR, `bbr v3` = Google's BBRv3 module (reports `/sys/module/tcp_bbr/version`), `bbr v2` = the v2 alpha, otherwise the name (`cubic`, `reno`, ...). | `getsockopt(TCP_CONGESTION)` |
| `CWND` | Congestion window: data allowed in flight before waiting for ACKs. | `tcpi_snd_cwnd × tcpi_snd_mss` |
| `Buf S: R:` | Socket send / receive buffer sizes as the kernel reports them. Linux reports double the requested value. | `SO_SNDBUF`, `SO_RCVBUF` |
| `Open` | Congestion state: Open, Disorder, CWR, Recovery, Loss. | `tcpi_ca_state` |
| `~KB/s` | CWND ÷ RTT: the most the current window allows per second. This is how the original stream bar computes it (13.0 MB ÷ 96.3 ms ≈ 138k KB/s). A ceiling, not measured traffic. | computed |
| `Alloc` | JVM allocation rate in MB/s, rolling 1 s. | `ThreadMXBean.getTotalThreadAllocatedBytes()` delta |
| `CPU` | Server process CPU time as a share of all cores, rolling 1 s. | `OperatingSystemMXBean.getProcessCpuTime()` delta |
| `⚠ sndbuf cap` | The kernel held back sending because the send buffer was full. Checked every tick, kept on screen for 1 s so it is readable. | `tcpi_sndbuf_limited` increased |
| `fly:N` | Your 3D movement speed in blocks/s, per tick (walk ≈ 4.3, sprint ≈ 5.6, creative fly ≈ 10.9). | server-side position delta × 20 |

Units are binary (1 KB = 1024 bytes).

## Proxies, jumbo frames and localhost

- **Single server:** the bar shows the player's real connection, normally `MSS normal (1448/…)`.
- **Behind Velocity or Bungee:** the backend only has a socket to the proxy, so the bar shows the **proxy ↔ server** link. This is where jumbo frames appear: if both machines sit on a private network with MTU 9000, you will see `MSS jumbo (8948/…)` and an RTT near 0.1 ms.
- **Joining your own server on localhost:** the loopback interface has a 65536 MTU, so you will see `MSS jumbo (65483/…)`. That is loopback, not a jumbo-frame network.

To enable jumbo frames between a proxy and a backend, set the MTU to 9000 on the private interface of both machines (for example `ip link set dev eth1 mtu 9000`, made permanent in netplan or systemd-networkd), check it with `ping -M do -s 8972 <other-host>`, and point the proxy at the backend's private IP. The switch or provider network must support it; the public internet does not.

## How it finds the socket

`ChannelResolver` walks from `CraftPlayer#getHandle()` to the player's packet listener, its `Connection`, and the Netty `Channel` by field type, so it works across Paper versions without compiling against server internals. `SocketProbe` takes the file descriptor from the epoll channel and reads `tcp_info` with JNA. If JNA is missing it falls back to Netty's `EpollTcpInfo`, which lacks `delivery_rate` and `sndbuf_limited`; then `⚠ sndbuf cap` uses the rule "CWND larger than the usable half of SO_SNDBUF".

## Building

```bash
./gradlew build
```

The plugin jar is `build/libs/NetBar-1.0.0.jar`. Drop it in your server's `plugins/` folder.

`./gradlew test` opens a real epoll loopback connection, reads it with the JNA reader, and checks every field against Netty's own `tcp_info`. It also checks that values taken from a stream frame reproduce the stream's bar.
