package com.example.skogliv_market.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AhSessionLogger {
    private static final Logger LOGGER = LoggerFactory.getLogger(AhSessionLogger.class);
    private static final Pattern AUCTION_TITLE = Pattern.compile(".*\\((\\d+)/(\\d+)\\).*");
    private static final int AUCTION_SLOT_COUNT = 45;

    private boolean active;
    private String lastPage;
    private Path currentLogFile;
    private Screen currentScreen;

    public boolean isActive() { return active; }

    public void onServerJoin(Minecraft client) {
        if (Utils.isSkogliv(client)) {
            LOGGER.info("Detected playing on skogliv, activating...");
            start();
        }
    }

    public void start() {
        active = true;
        lastPage = null;
        currentLogFile = null;
    }

    public void setCurrentScreen(Screen screen) {
        this.currentScreen = screen;
    }

    public void clearCurrentScreen(Screen screen) {
        if (this.currentScreen == screen) {
            this.currentScreen = null;
            this.lastPage = null;
        }
    }

    void capture() {
        Minecraft client = Minecraft.getInstance();
        Path directory = client.gameDirectory.toPath().resolve("skogliv-market").resolve("ah-logs");

        try {
            Files.createDirectories(directory);
            currentLogFile = directory.resolve("ah-" + Instant.now().toEpochMilli() + ".jsonl");
        } catch (IOException exception) {
            LOGGER.error("Failed to create a log file!", exception);
        }
    }

    public void tick(Minecraft client) {
        if (!active) return;
        if (!Utils.isSkogliv(client)) {
            stop();
            return;
        }

        captureContainer(client);
    }

    public void stop() {
        if (active) {
            LOGGER.info("Stopping skogliv-market session.");
            active = false;
            lastPage = null;
            currentLogFile = null;
        }
    }

    void captureContainer(Minecraft client) {
        if (client.player == null || currentScreen == null) return;

        Matcher title = AUCTION_TITLE.matcher(currentScreen.getTitle().getString().trim());

        if (!title.matches()) return;

        AbstractContainerMenu menu = client.player.containerMenu;
        if (menu == null) return;

        if (containsCancellationItem(client, menu)) {
            lastPage = null;
            return;
        }

        List<AuctionEntry> entries = new ArrayList<>();

        for (int index = 0; index < Math.min(AUCTION_SLOT_COUNT, menu.slots.size()); index++) {
            ItemStack stack = menu.slots.get(index).getItem();
            if (!stack.isEmpty()) {
                entries.add(formatAuction(stack, client));
            }
        }

        entries.sort(Comparator.comparingInt(AuctionEntry::remainingSeconds));
        String page = title.group(1) + "/" + title.group(2) + "|" + entries.stream().map(AuctionEntry::json).reduce("", (a, b) -> a + "|" + b);

        if (!page.equals(lastPage) && !entries.isEmpty()) {
            lastPage = page;
            for (AuctionEntry entry : entries) {
                writeRaw(entry.json() + "\n");
            }
        }
    }

    private void writeRaw(String line) {
        if (currentLogFile == null) {
            Minecraft client = Minecraft.getInstance();
            Path directory = client.gameDirectory.toPath().resolve("skogliv-market").resolve("ah-logs");
            try {
                Files.createDirectories(directory);
                currentLogFile = directory.resolve("ah-" + Instant.now().toEpochMilli() + ".jsonl");
            } catch (IOException e) {
                LOGGER.error("Failed to create log directory", e);
                return;
            }
        }
        try {
            Files.writeString(currentLogFile, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOGGER.error("Failed to write auction entry", e);
        }
    }

    private boolean containsCancellationItem(Minecraft client, AbstractContainerMenu menu) {
        for (int index = 0; index < Math.min(AUCTION_SLOT_COUNT, menu.slots.size()); index++) {
            ItemStack stack = menu.slots.get(index).getItem();
            for (Component line : Screen.getTooltipFromItem(client, stack)) {
                String normalized = normalize(line.getString());
                if (normalized.contains("klikk for a kansellere din auksjon") || (normalized.contains("kansellere") && normalized.contains("auksjon"))) return true;
            }
        }
        return false;
    }

    private AuctionEntry formatAuction(ItemStack stack, Minecraft client) {
        String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        List<String> tooltip = Screen.getTooltipFromItem(client, stack).stream().map(Component::getString).toList();

        String displayName = stack.getHoverName().getString();

        String price = findNumber(tooltip, "pris");
        String itemPrice = calculateItemPrice(price, stack.getCount());

        String remaining = findText(tooltip, "utgar om", "tid igjen", "tid_igjen");

        StringBuilder json = new StringBuilder();
        json.append("{\"").append(escape(itemId)).append("\":{").append("\"name\":\"").append(escape(displayName)).append("\"")
                .append(",\"price\":").append(numberOrZero(price))
                .append(",\"item-price\":").append(numberOrZero(itemPrice)).append(",\"count\":").append(stack.getCount())
                .append(",\"time-left\":\"").append(escape(remaining)).append("\"");

        List<String> enchantments = findEnchantments(stack);

        if (!enchantments.isEmpty()) {
            json.append(",\"enchantments\":[");
            appendStrings(json, enchantments);
            json.append("]");
        }

        String nbt = encodeItemStack(stack, client);

        if (!nbt.isEmpty()) {
            json.append(",\"nbt\":").append(nbt);
        }

        return new AuctionEntry(json.append("}}").toString(), parseRemainingSeconds(remaining));
    }

    private List<String> findEnchantments(ItemStack stack) {
        List<String> list = new ArrayList<>();
        ItemEnchantments enchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (Holder<Enchantment> holder : enchantments.keySet()) {
            int level = enchantments.getLevel(holder);
            String name = holder.unwrapKey().map(k -> k.identifier().toString()).orElse(holder.getRegisteredName());
            list.add(name + " " + level);
        }
        return list;
    }

    private String encodeItemStack(ItemStack stack, Minecraft client) {
        if (client.level == null) return "";
        try {
            var result = ItemStack.CODEC.encodeStart(client.level.registryAccess().createSerializationContext(NbtOps.INSTANCE), stack);
            return result.result().flatMap(Tag::asString).orElse("");
        } catch (Exception e) {
            return "";
        }
    }

    private static String normalize(String input) {
        if (input == null) return "";
        return input.toLowerCase(Locale.ROOT)
                .replace("æ", "a")
                .replace("ø", "o")
                .replace("å", "a")
                .replace("é", "e");
    }

    private static String findNumber(List<String> tooltip, String prefix) {
        for (String line : tooltip) {
            String norm = normalize(line);
            if (norm.contains(normalize(prefix))) {
                Matcher m = Pattern.compile("(\\d[\\d\\s.,]*)").matcher(line);
                if (m.find()) {
                    return m.group(1).replaceAll("[^0-9]", "");
                }
            }
        }
        return "0";
    }

    private static String calculateItemPrice(String priceStr, int count) {
        try {
            long price = Long.parseLong(priceStr);
            if (count <= 0) count = 1;
            return String.valueOf(price / count);
        } catch (Exception e) {
            return "0";
        }
    }

    private static String findText(List<String> tooltip, String... keywords) {
        for (String line : tooltip) {
            String norm = normalize(line);
            for (String kw : keywords) {
                if (norm.contains(normalize(kw))) {
                    int colon = line.indexOf(':');
                    if (colon >= 0 && colon + 1 < line.length()) {
                        return line.substring(colon + 1).trim();
                    }
                    return line.trim();
                }
            }
        }
        return "";
    }

    private static String numberOrZero(String num) {
        if (num == null || num.isBlank()) return "0";
        return num.trim();
    }

    private static void appendStrings(StringBuilder sb, List<String> list) {
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(escape(list.get(i))).append("\"");
        }
    }

    private static int parseRemainingSeconds(String remaining) {
        if (remaining == null || remaining.isEmpty()) return 0;
        int total = 0;
        Matcher d = Pattern.compile("(\\d+)\\s*d").matcher(remaining);
        if (d.find()) total += Integer.parseInt(d.group(1)) * 86400;
        Matcher h = Pattern.compile("(\\d+)\\s*t").matcher(remaining);
        if (h.find()) total += Integer.parseInt(h.group(1)) * 3600;
        Matcher m = Pattern.compile("(\\d+)\\s*m").matcher(remaining);
        if (m.find()) total += Integer.parseInt(m.group(1)) * 60;
        Matcher s = Pattern.compile("(\\d+)\\s*s").matcher(remaining);
        if (s.find()) total += Integer.parseInt(s.group(1));
        return total;
    }

    private static String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public record AuctionEntry(String json, int remainingSeconds) {}
}