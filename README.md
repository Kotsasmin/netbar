# netbar

paper plugin that puts your tcp connection stats in the actionbar, read straight from the linux kernel every tick

```
RTT 96.3±3.6ms | MSS jumbo (8948/8948 adv:8948) | CC bbr v1 | CWND 13.0 MB | Buf S:8.0 MB R:8.0 MB | ✔ | ~138197 KB/s | Alloc 565.8 MB/s | CPU 7.6% | fly:2.0
```

runs on paper 1.8.8 through 26.3, linux only, java 8+. anything your server cant measure just gets left off

## usage

- `/netbar toggle` - on/off (off by default)
- `/netbar mode classic|full|short` - full puts everything in a sidebar
- `/netbar watch <player>` - see someone elses connection
- `/netbar trace [player]` - traceroute, no root needed
- `/netbar status` - whats working on your server and why not
- `/netbar help` - what every field means

needs `netbar.use` (ops by default)

the ✔ goes yellow when something could be better and turns into a red ✘ when something is actually wrong. limits are in `config.yml`, `/netbar reload` after changing them

## good to know

- behind velocity/bungee you see the proxy link, not the players actual internet
- on localhost RTT sits around 20-40ms because of delayed ACKs, its not real lag
- it costs about 0.15% of a tick per admin with the bar on, nothing when nobody uses it

## build

```
./gradlew build
```
