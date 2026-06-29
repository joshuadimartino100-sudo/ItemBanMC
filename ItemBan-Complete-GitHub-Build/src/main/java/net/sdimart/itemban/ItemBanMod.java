package net.sdimart.itemban;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.command.CommandRegistryAccess;
import net.minecraft.command.argument.ItemStackArgument;
import net.minecraft.command.argument.ItemStackArgumentType;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public class ItemBanMod implements DedicatedServerModInitializer {
    public static final String MOD_ID = "itemban";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("itemban.json");

    private static Config config = new Config();
    private static final Set<Identifier> bannedItems = new LinkedHashSet<>();
    private static int tickCounter = 0;

    @Override
    public void onInitializeServer() {
        loadConfig();
        registerCommands();
        registerEvents();
    }

    private static void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(literal("itemban")
                .requires(source -> source.hasPermissionLevel(4))
                .then(literal("hand").executes(ItemBanMod::banHand))
                .then(literal("reload").executes(ItemBanMod::reloadCommand))
                .then(argument("item", ItemStackArgumentType.itemStack(registryAccess))
                    .executes(ctx -> banItem(ctx, ItemStackArgumentType.getItemStackArgument(ctx, "item")))));

            dispatcher.register(literal("itemunban")
                .requires(source -> source.hasPermissionLevel(4))
                .then(literal("hand").executes(ItemBanMod::unbanHand))
                .then(argument("item", ItemStackArgumentType.itemStack(registryAccess))
                    .executes(ctx -> unbanItem(ctx, ItemStackArgumentType.getItemStackArgument(ctx, "item")))));

            dispatcher.register(literal("itembanlist")
                .requires(source -> source.hasPermissionLevel(4))
                .executes(ItemBanMod::listBans));
        });
    }

    private static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            tickCounter++;
            int interval = Math.max(1, config.inventoryCheckTicks);
            if (tickCounter % interval == 0) {
                for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                    removeBannedItems(player, true);
                }
            }
        });

        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack stack = player.getStackInHand(hand);
            if (!world.isClient && isBanned(stack)) {
                if (config.notifyPlayers) {
                    player.sendMessage(Text.literal("This item is banned on this server."), true);
                }
                return TypedActionResult.fail(stack);
            }
            return TypedActionResult.pass(stack);
        });
    }

    private static int banItem(CommandContext<ServerCommandSource> ctx, ItemStackArgument arg) {
        Item item = arg.getItem();
        Identifier id = Registries.ITEM.getId(item);
        bannedItems.add(id);
        saveConfigFromMemory();
        ctx.getSource().sendFeedback(() -> Text.literal("Banned " + id), true);
        return 1;
    }

    private static int unbanItem(CommandContext<ServerCommandSource> ctx, ItemStackArgument arg) {
        Item item = arg.getItem();
        Identifier id = Registries.ITEM.getId(item);
        boolean removed = bannedItems.remove(id);
        saveConfigFromMemory();
        ctx.getSource().sendFeedback(() -> Text.literal(removed ? "Unbanned " + id : id + " was not banned"), true);
        return removed ? 1 : 0;
    }

    private static int banHand(CommandContext<ServerCommandSource> ctx) {
        try {
            ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
            ItemStack stack = player.getMainHandStack();
            if (stack.isEmpty()) {
                ctx.getSource().sendError(Text.literal("Hold an item in your main hand first."));
                return 0;
            }
            Identifier id = Registries.ITEM.getId(stack.getItem());
            bannedItems.add(id);
            saveConfigFromMemory();
            ctx.getSource().sendFeedback(() -> Text.literal("Banned " + id), true);
            removeBannedItems(player, false);
            return 1;
        } catch (Exception e) {
            ctx.getSource().sendError(Text.literal("This command must be used by a player."));
            return 0;
        }
    }

    private static int unbanHand(CommandContext<ServerCommandSource> ctx) {
        try {
            ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
            ItemStack stack = player.getMainHandStack();
            if (stack.isEmpty()) {
                ctx.getSource().sendError(Text.literal("Hold an item in your main hand first."));
                return 0;
            }
            Identifier id = Registries.ITEM.getId(stack.getItem());
            boolean removed = bannedItems.remove(id);
            saveConfigFromMemory();
            ctx.getSource().sendFeedback(() -> Text.literal(removed ? "Unbanned " + id : id + " was not banned"), true);
            return removed ? 1 : 0;
        } catch (Exception e) {
            ctx.getSource().sendError(Text.literal("This command must be used by a player."));
            return 0;
        }
    }

    private static int reloadCommand(CommandContext<ServerCommandSource> ctx) {
        loadConfig();
        ctx.getSource().sendFeedback(() -> Text.literal("Reloaded ItemBan config. Banned items: " + bannedItems.size()), true);
        return 1;
    }

    private static int listBans(CommandContext<ServerCommandSource> ctx) {
        if (bannedItems.isEmpty()) {
            ctx.getSource().sendFeedback(() -> Text.literal("No items are currently banned."), false);
            return 1;
        }
        List<String> ids = bannedItems.stream().map(Identifier::toString).sorted().toList();
        ctx.getSource().sendFeedback(() -> Text.literal("Banned items: " + String.join(", ", ids)), false);
        return ids.size();
    }

    private static boolean isBanned(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return bannedItems.contains(Registries.ITEM.getId(stack.getItem()));
    }

    private static void removeBannedItems(ServerPlayerEntity player, boolean notify) {
        int removedStacks = 0;
        for (int i = 0; i < player.getInventory().size(); i++) {
            ItemStack stack = player.getInventory().getStack(i);
            if (isBanned(stack)) {
                player.getInventory().setStack(i, ItemStack.EMPTY);
                removedStacks++;
            }
        }

        if (removedStacks > 0) {
            player.getInventory().markDirty();
            if (notify && config.notifyPlayers) {
                player.sendMessage(Text.literal("Banned item removed from your inventory."), true);
            }
            if (notify && config.notifyAdmins) {
                notifyAdmins(player.getServer(), "[ItemBan] Removed banned item stack(s) from " + player.getName().getString());
            }
        }
    }

    private static void notifyAdmins(MinecraftServer server, String message) {
        if (server == null) return;
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            if (server.getPlayerManager().isOperator(player.getGameProfile())) {
                player.sendMessage(Text.literal(message), false);
            }
        }
    }

    private static void loadConfig() {
        try {
            if (!Files.exists(CONFIG_PATH)) {
                config = new Config();
                saveConfigFromMemory();
                return;
            }
            try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
                Config loaded = GSON.fromJson(reader, Config.class);
                config = loaded == null ? new Config() : loaded;
            }
        } catch (IOException | JsonParseException e) {
            config = new Config();
            System.err.println("[ItemBan] Could not read config/itemban.json. Using defaults. " + e.getMessage());
        }

        bannedItems.clear();
        if (config.bannedItems != null) {
            for (String raw : config.bannedItems) {
                try {
                    Identifier id = Identifier.of(raw);
                    if (Registries.ITEM.containsId(id)) {
                        bannedItems.add(id);
                    } else {
                        System.err.println("[ItemBan] Unknown item in config: " + raw);
                    }
                } catch (Exception e) {
                    System.err.println("[ItemBan] Invalid item id in config: " + raw);
                }
            }
        }
        saveConfigFromMemory();
    }

    private static void saveConfigFromMemory() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            if (config == null) config = new Config();
            config.bannedItems = bannedItems.stream().map(Identifier::toString).sorted().toList();
            try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
                GSON.toJson(config, writer);
            }
        } catch (IOException e) {
            System.err.println("[ItemBan] Could not save config/itemban.json: " + e.getMessage());
        }
    }

    public static class Config {
        public boolean deleteItems = true;
        public boolean notifyPlayers = true;
        public boolean notifyAdmins = true;
        public int inventoryCheckTicks = 5;
        public List<String> bannedItems = new ArrayList<>();
    }
}
