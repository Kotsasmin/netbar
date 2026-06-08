package com.kotsasmin.socketguard.mixin;

import net.minecraft.network.Connection;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.buffer.ByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
public abstract class ConnectionMixin {

    @Shadow private Channel channel;

    @Inject(method = "channelActive", at = @At("TAIL"))
    private void onChannelActive(ChannelHandlerContext context, CallbackInfo ci) {
        if (this.channel != null && this.channel.pipeline().get("socketguard_byte_counter") == null) {
            this.channel.pipeline().addFirst("socketguard_byte_counter", new io.netty.channel.ChannelDuplexHandler() {
                @Override
                public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
                    if (msg instanceof ByteBuf) {
                        com.kotsasmin.socketguard.telemetry.TelemetryManager.getInstance().bytesReceived += ((ByteBuf) msg).readableBytes();
                    }
                    super.channelRead(ctx, msg);
                }

                @Override
                public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
                    if (msg instanceof ByteBuf) {
                        com.kotsasmin.socketguard.telemetry.TelemetryManager.getInstance().bytesSent += ((ByteBuf) msg).readableBytes();
                    }
                    super.write(ctx, msg, promise);
                }
            });
        }
    }
}
