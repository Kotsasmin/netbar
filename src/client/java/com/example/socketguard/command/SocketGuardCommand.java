package com.example.socketguard.command;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

public class SocketGuardCommand {
    public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(ClientCommandManager.literal("socketguard")
            .then(ClientCommandManager.literal("help")
                .executes(context -> {
                    FabricClientCommandSource source = context.getSource();
                    source.sendFeedback(Component.literal("=== SocketGuard HUD Guide ===").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
                    
                    sendHelpLine(source, "RTT", "Round Trip Time (ms) ± standard deviation");
                    sendHelpLine(source, "MSS", "Maximum Segment Size of TCP packets");
                    sendHelpLine(source, "CWND", "Congestion Window (size of data in flight)");
                    sendHelpLine(source, "Buf S/R", "Socket Send/Receive Buffer allocation (MB)");
                    sendHelpLine(source, "Throughput", "Network data transfer rate (KB/s)");
                    sendHelpLine(source, "Alloc", "Java Heap memory allocation rate (MB/s)");
                    sendHelpLine(source, "CPU", "Client thread CPU usage percentage");
                    sendHelpLine(source, "sndbuf cap", "Warning: Network send buffer saturated (packets stalling)");
                    sendHelpLine(source, "fly", "Number of ticks player has been flying");
                    sendHelpLine(source, "spd", "Horizontal velocity (Blocks Per Second)");
                    sendHelpLine(source, "gnd", "Is on ground boolean (1=true, 0=false)");
                    sendHelpLine(source, "rng", "Packet registration delay / hit response (ms)");
                    sendHelpLine(source, "CPS L/R", "Clicks Per Second (Left/Right) over 1s window");
                    sendHelpLine(source, "lastHit", "Exact distance to target hitbox on last hit (blocks)");
                    sendHelpLine(source, "FovS", "Field of View Scale (dynamic modifier)");
                    sendHelpLine(source, "coll", "Collision flags Horizontal/Vertical (1=colliding, 0=free)");
                    sendHelpLine(source, "lim", "Slipperiness/Drag coefficient of current block");

                    return 1;
                })
            )
        );
    }

    private static void sendHelpLine(FabricClientCommandSource source, String metric, String desc) {
        source.sendFeedback(Component.literal("- ").withStyle(ChatFormatting.GRAY)
            .append(Component.literal(metric).withStyle(ChatFormatting.AQUA))
            .append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
            .append(Component.literal(desc).withStyle(ChatFormatting.WHITE)));
    }
}
