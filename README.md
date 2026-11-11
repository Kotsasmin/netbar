# netbar

paper plugin that shows your connection stats in the actionbar, straight from the linux kernel. updates every tick (20 times a second)

```
RTT 96.3±3.6ms | MSS jumbo (8948/8948 adv:8948) | CC bbr v1 | CWND 13.0 MB | Buf S:8.0 MB R:8.0 MB | ✔ | ~138197 KB/s | Alloc 565.8 MB/s | CPU 7.6% | fly:2.0
```

works on **paper 1.8.8 up to 26.3** (tested 1.8.8, 1.12.2, 1.16.5, 1.20.4, 1.21.11 and 26.3). linux only, java 8+. if something doesnt work on your version it just leaves it off the bar and `/netbar status` tells you why

## commands

| command | what it does |
|---|---|
| `/netbar toggle` | turn the bar on/off for you. off by default, remembered per admin |
| `/netbar mode classic` | the stream style bar (default) |
| `/netbar mode full` | evrything in one sidebar, one value per line. title says if everything is alright or whats the problem |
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

the full mode sidebar also has: queue delay (bufferbloat), header overhead %, pacing rate, real upload/download, unsent bytes, retransmits + lost packets, minecraft packets per second, TPS and MSPT, and rwnd cap

## the ✔ / ✘ thing

green ✔ means everything is fine. red ✘ means something isnt, and in full/short mode it says what. it checks:

TCP state (not recovering from loss), RTT ≤ 150ms, jitter ≤ 50ms, queue delay ≤ 100ms, retransmits ≤ 5/s, congestion control is bbr, no buffer caps, unsent ≤ 256KB, TPS ≥ 18, MSPT ≤ 50, CPU ≤ 90%

all limits are in `config.yml`. if your server cant measure something that check is skipped not failed

### colours

same in every mode and they change every tick:

- green = good
- orange = ok but could be better
- red = bad, and its the exact limit that gives you the ✘ (so cubic shows up red if you require bbr)
- aqua = just info, not graded

## notes

- behind a proxy you see the proxy <-> server link, not the players internet
- on localhost RTT can sit around 20-40ms, thats delayed ACKs not real lag
- trace only does ipv4 and a lot of home routers dont answer the last hop

## build

```
./gradlew build
```

jar ends up in `build/libs`. github actions builds it on every push too
