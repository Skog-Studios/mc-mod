package com.example.skogliv_market.client;

import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AhSessionLogger {
    private static final Logger LOGGER = LoggerFactory.getLogger(AhSessionLogger.class);
    private boolean active;

    public boolean isActive() { return active; }

    public void onServerJoin(Minecraft client) {
        if (Utils.isSkogliv(client)) {
            LOGGER.info("Detected playing on skogliv, activating...");
            start();
        }
    }

    public void start() {
        active = true;
    }

    public void tick(Minecraft client) {
        if (!active) return;
        if (!Utils.isSkogliv(client)) {
            stop();
            return;
        }

        // Add work to run each tick while this logger is active here.
    }

    public void stop() {
        if (active) {
            LOGGER.info("Stopping skogliv-market session.");
            active = false;
        }
    }
}