# netbar

paper plugin that shows your connection stats in the actionbar. updates every tick, numbers come straight from the linux kernel

```
RTT 96.3±3.6ms | MSS jumbo (8948/8948 adv:8948) | CC bbr v1 | CWND 13.0 MB | Buf S:8.0 MB R:8.0 MB | Open | ~138197 KB/s | Alloc 565.8 MB/s | CPU 7.6% | fly:2.0
```

works on paper 1.21 up to 26.3, linux only (needs the epoll transport which is on by default). java 21+

## commands

- `/netbar toggle` - turn it on/off, its off by default and remembers it per admin
- `/netbar help` - explains what evrything means
- `/netbar status` - debug stuff

only ops can use it (`netbar.use`)

## quick notes

- RTT = ping the kernel sees, CWND = congestion window, Buf = socket buffers, CC = congestion control (bbr/cubic etc)
- MSS jumbo means big packets. if your behind a proxy you'll see the proxy <-> server link, on localhost you get 65483 from loopback
- ⚠ sndbuf cap only shows up when the send buffer is actually full
- fly = how fast you're moving in blocks/s

## build

```
./gradlew build
```

jar ends up in `build/libs`. github actions builds it on every push too
