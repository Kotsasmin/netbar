# netbar

paper plugin that shows your connection stats in the actionbar, straight from the linux kernel. updates every tick (20 times a second)

```
RTT 96.3±3.6ms | MSS jumbo (8948/8948 adv:8948) | CC bbr v1 | CWND 13.0 MB | Buf S:8.0 MB R:8.0 MB | ✔ | ~138197 KB/s | Alloc 565.8 MB/s | CPU 7.6% | fly:2.0
```

works on **paper 1.8.8 up to 26.3** (tested 1.8.8, 1.12.2, 1.16.5, 1.20.4, 1.21.11 and 26.3). linux only, java 8+. if something doesnt work on your version it just leaves it off the bar and `/netbar status` tells you why

## commands

| command | what it does |
|---|---|
| `/netbar toggle` | turn the bar on/off for you. off by default, remembered per admin. picking a mode or watching someone turns it on too |
| `/netbar mode classic` | the stream style bar (default) |
| `/netbar mode full` | evrything in one sidebar, one value per line. title says if everything is alright, and whats wrong is listed right under it |
| `/netbar mode short` | small one line version |
| `/netbar watch <player>` | look at someone elses connection. `/netbar watch` to go back to yours |
| `/netbar trace [player]` | traceroute to a player, hop by hop (no root needed) |
| `/netbar status` | whats working on this server + every health check with its value |
| `/netbar reload` | reload config.yml |
| `/netbar help` | explains every field in game |

permission: `netbar.use` (ops by default). mode and on/off are saved in `plugins/NetBar/settings.yml`

## whats on the bar

- **RTT** - round trip the kernel sees ± jitter
- **MSS** - packet size. `jumbo` = big packets (proxy <-> server on a 9000 MTU network, or localhost), `normal` = regular internet
- **CC** - congestion control on the socket. bbr v1 / bbr v3 / cubic etc
- **CWND** - congestion window
- **Buf** - socket send/receive buffers
- **✔ / ✘** - health check, see below
- **~KB/s** - CWND ÷ RTT, the max the window allows (same math as the stream bar)
- **Alloc / CPU** - server memory allocation rate and cpu
- **⚠ sndbuf cap** - only shows when the send buffer is actually full
- **fly** - how fast you move in blocks/s

the full mode sidebar also has: queue delay (bufferbloat), header overhead %, pacing rate, real upload/download, unsent bytes, retransmits + lost packets, minecraft packets per second, TPS and MSPT, heap used/max with how long ago the last GC was (you see it drop evry time GC runs), the whole machines CPU and RAM used/total, and rwnd cap

## the ✔ / ✘ thing

- green ✔ everything is alright
- yellow ✔ something is wrong (could be better, like cubic instead of bbr)
- red ✘ something is very wrong

in full mode the sidebar title says that and the lines under it list whats wrong, red ones first then yellow (wraps if its long). short mode puts them in brackets. it checks:

| value | green | yellow | red |
|---|---|---|---|
| RTT | ≤ 75 ms | ≤ 150 ms | > 150 ms |
| jitter | ≤ 25 ms | ≤ 50 ms | > 50 ms |
| queue delay | ≤ 50 ms | ≤ 100 ms | > 100 ms |
| retransmits | 0/s | 1-5/s | > 5/s |
| lost | 0 | > 0 | |
| unsent | ≤ 64 KB | ≤ 256 KB | > 256 KB |
| CC | bbr | cubic etc | (red if `non-bbr: fail`) |
| TCP state | Open | Disorder, CWR | Recovery, Loss |
| TPS | ≥ 19.5 | ≥ 18 | < 18 |
| MSPT | ≤ 40 ms | ≤ 50 ms | > 50 ms |
| server CPU | ≤ 60% | ≤ 90% | > 90% |
| machine CPU | ≤ 70% | ≤ 90% | > 90% |
| machine RAM | ≤ 80% | ≤ 90% | > 90% |
| heap after GC | ≤ 70% | ≤ 85% | > 85% |
| alloc | ≤ 1000 MB/s | ≤ 3000 MB/s | > 3000 MB/s |
| packets | ≤ 1500/s | ≤ 4000/s | > 4000/s |
| sndbuf / rwnd cap | | | when its full |

heap is checked right after a GC, not before. before a GC its always almost full so that would just flash red all the time

all limits are in `config.yml`. if your server cant measure something that check is skipped not failed

### colours

same in every mode and they change every tick:

- green = good
- orange = ok but could be better
- red = bad, and its the exact limit that gives you the ✘ (so cubic shows up red if you require bbr)
- aqua = just info, not graded

## notes

- behind a proxy you see the proxy <-> server link, not the players internet. netbar detects velocity/bungee and `/netbar help` tells you which fields that changes
- on localhost RTT can sit around 20-40ms, thats delayed ACKs not real lag
- trace only does ipv4 and a lot of home routers dont answer the last hop

## is it heavy?

no. measured: about 25 µs per admin per tick with the bar on, plus about 50 µs per tick for the cpu/ram/heap sampling. thats ~0.15% of a tick. with nobody using the bar it does basically nothing

## build

```
./gradlew build
```

jar ends up in `build/libs`. github actions builds it on every push too
