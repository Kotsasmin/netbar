package com.kotsasmin.socketguard;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SocketGuardMod implements ModInitializer {
	public static final String MOD_ID = "socketguard";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		LOGGER.info("Initializing SocketGuard Mod");
	}
}
