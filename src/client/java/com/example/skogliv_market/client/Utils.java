package com.example.skogliv_market.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

public class Utils {
    public static boolean isSkogliv(Minecraft client) {
        ServerData server = client.getCurrentServer();
        if (server == null || server.ip == null) return false;
        String address = server.ip.trim().toLowerCase(java.util.Locale.ROOT);
        int colon = address.indexOf(':');
        if (colon >= 0) address = address.substring(0, colon);
        return address.equals("skogliv.no") || address.endsWith(".skogliv.no");
    }
}
