package com.kotsasmin.socketguard.client;

import com.kotsasmin.socketguard.command.SocketGuardCommand;
import com.kotsasmin.socketguard.telemetry.TelemetryManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

public class SocketGuardClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			TelemetryManager.getInstance().tick(client);
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
			SocketGuardCommand.register(dispatcher);
		});
	}
}
