# SocketGuard

A comprehensive Fabric mod for Minecraft 1.21.1 that integrates advanced network, hardware, and player telemetry directly into the HUD.

## Features
- **TCP Emulation Metrics**: Displays RTT, MSS, CWND, and socket states directly on the action bar.
- **Hardware Performance**: Real-time JVM memory allocation speed and CPU load tracking.
- **Player Stats**: Ground state, reach, speeds, and CPS counting metrics.

## Commands
`/socketguard help` - View a color-coded legend of the telemetry data displayed on screen.
`/socketguard toggle` - Toggle the visibility of the SocketGuard HUD.

## Building from source
This project uses the Gradle wrapper and the Fabric Loom toolchain.

```bash
# Build the mod
./gradlew build
```
The compiled jar will be available in the `build/libs` directory.
