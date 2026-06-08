package com.example.socketguard.mixin;

import com.example.socketguard.telemetry.TelemetryManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public class InGameHudMixin {
    @Inject(method = "render", at = @At("TAIL"))
    private void onRender(GuiGraphics context, DeltaTracker tickDelta, CallbackInfo ci) {
        TelemetryManager tm = TelemetryManager.getInstance();
        Font tr = ((Gui) (Object) this).getFont();

        int width = context.guiWidth();
        int y = context.guiHeight() - 40; 
        
        if (!tm.showHud) return;

        String rawGroup1 = "RTT 13.5±10.2ms | MSS jumbo (8948/5774 adv:8948) | CWND 517.5 KB | Buf S:32.0 MB R:32.0 MB | 38387 KB/s | Alloc 621.8 MB/s | CPU 9.6%" + 
            (tm.sndbufCap ? " | ⚠ sndbuf cap" : "") + (tm.flyTicks > 0 ? " | fly:" + tm.flyTicks : "");

        int textWidth = tr.width(rawGroup1);
        int x = (width - textWidth) / 2;

        int currentX = x;
        currentX = renderPiece(context, tr, "RTT ", 0xFFFFFFFF, currentX, y); 
        currentX = renderPiece(context, tr, String.format("%.1f", tm.rtt), tm.rtt > 50 ? 0xFFFF5555 : 0xFF55FF55, currentX, y); 
        currentX = renderPiece(context, tr, String.format("±%.1f", tm.rttVariance), 0xFFFFFFFF, currentX, y);
        currentX = renderPiece(context, tr, "ms", 0xFFAAAAAA, currentX, y); 

        currentX = renderPiece(context, tr, " | MSS ", 0xFFAAAAAA, currentX, y);
        
        // Split MSS into green and gray
        String[] mssParts = tm.mss.split(" ", 2);
        if (mssParts.length > 1) {
            currentX = renderPiece(context, tr, mssParts[0], 0xFF55FF55, currentX, y);
            currentX = renderPiece(context, tr, " " + mssParts[1], 0xFFAAAAAA, currentX, y);
        } else {
            currentX = renderPiece(context, tr, tm.mss, 0xFF55FF55, currentX, y);
        }

        currentX = renderPiece(context, tr, " | CWND ", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.format("%.1f MB", tm.cwndKb / 1024.0), 0xFF55FF55, currentX, y);

        currentX = renderPiece(context, tr, " | Buf S:", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.format("%.1f MB", tm.bufSendMb), 0xFF55FFFF, currentX, y); 
        currentX = renderPiece(context, tr, " R:", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.format("%.1f MB", tm.bufRecvMb), 0xFF55FFFF, currentX, y);

        currentX = renderPiece(context, tr, " | ", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.format("%d KB/s", tm.throughputKbps), 0xFFAAAAAA, currentX, y);

        currentX = renderPiece(context, tr, " | Alloc ", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.format("%.1f MB/s", tm.allocMbPerSec), 0xFF55FFFF, currentX, y);

        currentX = renderPiece(context, tr, " | CPU ", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.format("%.1f%%", tm.cpuPercentage), 0xFF55FFFF, currentX, y);

        if (tm.sndbufCap) {
            currentX = renderPiece(context, tr, " | ", 0xFFAAAAAA, currentX, y);
            currentX = renderPiece(context, tr, "⚠ sndbuf cap", 0xFFFFAA00, currentX, y); 
        }

        if (tm.flyTicks > 0) {
            currentX = renderPiece(context, tr, " | fly:", 0xFFAAAAAA, currentX, y);
            currentX = renderPiece(context, tr, String.valueOf(tm.flyTicks), 0xFFAAAAAA, currentX, y);
        }
    }

    private int renderPiece(GuiGraphics context, Font tr, String text, int color, int x, int y) {
        context.drawString(tr, text, x, y, color, true);
        return x + tr.width(text);
    }
}
