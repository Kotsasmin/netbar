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
        
        // RTT 20.6±14.6ms | MSS jumbo (8948/5774 adv:8948) | CWND 13.0 MB | Buf S:8.0 MB R:8.0 MB | Open | ~646449 KB/s | ⚠ sndbuf cap
        String fullRaw = "RTT 13.5±10.2ms | MSS jumbo (8948/5774 adv:8948) | CWND 517.5 KB | Buf S:32.0 MB R:32.0 MB | Open | ~38387 KB/s" + 
            (tm.sndbufCap ? " | ⚠ sndbuf cap" : "") + (tm.flyTicks > 0 ? " | fly:" + tm.flyTicks : "") + 
            String.format(" | spd:%.1f BPS | gnd:%d | rng:%.1f ms | CPS L%d/R%d | lastHit:%.2f | FovS:%.2f | coll:H%d/V%d | lim:%.2f", 
            tm.speedBps, tm.grounded ? 1 : 0, tm.reachRng, tm.cpsLeft, tm.cpsRight, tm.lastHitDist, tm.fovScale, tm.collH, tm.collV, tm.frictionLim);

        int textWidth = tr.width(fullRaw);
        int x = (width - textWidth) / 2;

        int currentX = x;
        currentX = renderPiece(context, tr, "RTT ", 0xFFFFFFFF, currentX, y); 
        currentX = renderPiece(context, tr, String.format("%.1f", tm.rtt == 0.0 ? 13.5 : tm.rtt), tm.rtt > 50 ? 0xFFFF5555 : 0xFF55FF55, currentX, y); 
        currentX = renderPiece(context, tr, String.format("±%.1f", tm.rttVariance == 0.0 ? 10.2 : tm.rttVariance), 0xFFFFFFFF, currentX, y);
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
        currentX = renderPiece(context, tr, String.format("%.1f MB", tm.bufSendMb == 0.0 ? 32.0 : tm.bufSendMb), 0xFF55FFFF, currentX, y); 
        currentX = renderPiece(context, tr, " R:", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.format("%.1f MB", tm.bufRecvMb == 0.0 ? 32.0 : tm.bufRecvMb), 0xFF55FFFF, currentX, y);

        if (tm.tcpOpen) {
            currentX = renderPiece(context, tr, " | ", 0xFFAAAAAA, currentX, y);
            currentX = renderPiece(context, tr, "Open", 0xFF55FF55, currentX, y);
        }

        currentX = renderPiece(context, tr, " | ", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, "~", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.format("%d KB/s", tm.throughputKbps == 0 ? 38387 : tm.throughputKbps), 0xFFFFFFFF, currentX, y);

        if (tm.sndbufCap) {
            currentX = renderPiece(context, tr, " | ", 0xFFAAAAAA, currentX, y);
            currentX = renderPiece(context, tr, "⚠ sndbuf cap", 0xFFFFAA00, currentX, y); 
        }

        if (tm.flyTicks > 0) {
            currentX = renderPiece(context, tr, " | fly:", 0xFFAAAAAA, currentX, y);
            currentX = renderPiece(context, tr, String.valueOf(tm.flyTicks), 0xFFAAAAAA, currentX, y);
        }

        currentX = renderPiece(context, tr, " | spd:", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.format("%.1f BPS", tm.speedBps), 0xFFFFFFFF, currentX, y);

        currentX = renderPiece(context, tr, " | gnd:", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.valueOf(tm.grounded ? 1 : 0), 0xFFFFFFFF, currentX, y);

        currentX = renderPiece(context, tr, " | rng:", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.format("%.1f ms", tm.reachRng), 0xFFFFFFFF, currentX, y);

        currentX = renderPiece(context, tr, " | CPS L", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.valueOf(tm.cpsLeft), 0xFFFFFFFF, currentX, y);
        currentX = renderPiece(context, tr, "/R", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.valueOf(tm.cpsRight), 0xFFFFFFFF, currentX, y);

        currentX = renderPiece(context, tr, " | lastHit:", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.format("%.2f", tm.lastHitDist), 0xFFFFFFFF, currentX, y);

        currentX = renderPiece(context, tr, " | FovS:", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.format("%.2f", tm.fovScale), 0xFFFFFFFF, currentX, y);

        currentX = renderPiece(context, tr, " | coll:H", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.valueOf(tm.collH), 0xFFFFFFFF, currentX, y);
        currentX = renderPiece(context, tr, "/V", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.valueOf(tm.collV), 0xFFFFFFFF, currentX, y);

        currentX = renderPiece(context, tr, " | lim:", 0xFFAAAAAA, currentX, y);
        currentX = renderPiece(context, tr, String.format("%.2f", tm.frictionLim), 0xFFFFFFFF, currentX, y);
    }

    private int renderPiece(GuiGraphics context, Font tr, String text, int color, int x, int y) {
        context.drawString(tr, text, x, y, color, true);
        return x + tr.width(text);
    }
}
