package com.kotsasmin.socketguard.command;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.ChatFormatting;

public class SocketGuardCommand {
    public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(ClientCommandManager.literal("socketguard")
            .then(ClientCommandManager.literal("help")
                .executes(context -> {
                    FabricClientCommandSource source = context.getSource();
                    source.sendFeedback(Component.literal("=== SocketGuard HUD Guide ===").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
                    
                    sendHelpLine(source, "RTT", "Round Trip Time (Latency) and jitter", 
                        "Your connection's exact Round-Trip latency to the server, measured at the network layer.\nThe ± represents connection jitter (variance).");
                    sendHelpLine(source, "MSS", "Maximum Segment Size", 
                        "Determines the payload size of TCP packets.\nCurrently reads 'n' because pure Java cannot safely extract low-level Kernel TCP_INFO without crashing on some OSs.");
                    sendHelpLine(source, "CWND", "TCP Congestion Window size", 
                        "The maximum amount of data the TCP stack allows to be in transit without receiving an acknowledgment.\nDynamically approximated based on throughput and latency.");
                    sendHelpLine(source, "Buf S/R", "Socket OS Buffer allocations", 
                        "Send/Receive Buffer sizes allocated by the OS kernel for this Minecraft connection.\nLarger buffers prevent packet stalling.");
                    sendHelpLine(source, "Throughput", "Real-time raw byte transfer rate", 
                        "The exact amount of data (in KB/s) currently passing through the socket.");
                    sendHelpLine(source, "Alloc", "Garbage Collection Memory Allocation", 
                        "Java Heap Memory Allocation Rate (MB/s).\nSpikes indicate memory leaks or heavy object creation.");
                    sendHelpLine(source, "TPS", "Estimated Server Ticks Per Second", 
                        "Approximated Server TPS calculated by measuring the time between World Time Update packets.");
                    sendHelpLine(source, "MSPT", "Server Milliseconds Per Tick", 
                        "Approximated server load. If this exceeds 50.0ms, the server cannot maintain 20 TPS and is lagging.");
                    sendHelpLine(source, "CPU", "Client thread CPU usage", 
                        "The exact CPU utilization percentage of the primary Minecraft Client Thread.");
                    sendHelpLine(source, "RAM", "Java Heap RAM usage", 
                        "The current amount of RAM actively used by the Minecraft Client in Megabytes.");
                    sendHelpLine(source, "sndbuf cap", "Network send queue warning", 
                        "WARNING: The TCP send buffer is 100% full.\nThe network stack is stalling until the server acknowledges packets.");
                    sendHelpLine(source, "Spd", "3D Movement Speed", 
                        "The exact speed of the player's movement in any direction (X, Y, Z).");
                    
                    return 1;
                })
            )
            .then(ClientCommandManager.literal("toggle")
                .executes(context -> {
                    com.kotsasmin.socketguard.telemetry.TelemetryManager.getInstance().showHud = !com.kotsasmin.socketguard.telemetry.TelemetryManager.getInstance().showHud;
                    context.getSource().sendFeedback(Component.literal("SocketGuard HUD: ").withStyle(ChatFormatting.GOLD)
                        .append(Component.literal(com.kotsasmin.socketguard.telemetry.TelemetryManager.getInstance().showHud ? "Enabled" : "Disabled").withStyle(com.kotsasmin.socketguard.telemetry.TelemetryManager.getInstance().showHud ? ChatFormatting.GREEN : ChatFormatting.RED)));
                    return 1;
                })
            )
        );
    }

    private static void sendHelpLine(FabricClientCommandSource source, String metric, String shortDesc, String hoverDetailedDesc) {
        source.sendFeedback(Component.literal("- ").withStyle(ChatFormatting.GRAY)
            .append(Component.literal(metric).withStyle(ChatFormatting.AQUA))
            .append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
            .append(Component.literal(shortDesc).withStyle(style -> 
                style.withColor(ChatFormatting.WHITE)
                     .withHoverEvent(new HoverEvent.ShowText(Component.literal(hoverDetailedDesc).withStyle(ChatFormatting.YELLOW)))
            )));
    }
}
