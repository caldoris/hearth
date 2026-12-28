package caldoris.hearth.command;

import caldoris.hearth.platform.ChatPiece;
import caldoris.hearth.platform.Platform;
import caldoris.hearth.social.HearthCommandLogic;
import caldoris.hearth.social.SocialService;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.Minecraft;

import java.util.List;

public final class HearthCommands {
    private static volatile String[] pendingOpen;

    private HearthCommands() {
    }

    public static void requestOpen(String kind, String arg) {
        pendingOpen = new String[]{kind, arg};
    }

    private static void suggest(SuggestionsBuilder builder, List<String> names) {
        String typed = builder.getRemainingLowerCase();
        for (String name : names) {
            if (name.toLowerCase().replace("\"", "").startsWith(typed.replace("\"", ""))) {
                builder.suggest(name);
            }
        }
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommands.literal("hearth")
                    .executes(context -> {
                        printHelp();
                        return 1;
                    })
                    .then(ClientCommands.literal("help")
                            .executes(context -> {
                                printHelp();
                                return 1;
                            }))
                    .then(ClientCommands.literal("guildchat")
                            .executes(context -> {
                                HearthCommandLogic.guildChat(null);
                                return 1;
                            })
                            .then(ClientCommands.argument("message", StringArgumentType.greedyString())
                                    .executes(context -> {
                                        HearthCommandLogic.guildChat(StringArgumentType.getString(context, "message"));
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("reply")
                            .then(ClientCommands.argument("message", StringArgumentType.greedyString())
                                    .executes(context -> {
                                        HearthCommandLogic.reply(StringArgumentType.getString(context, "message"));
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("msg")
                            .then(ClientCommands.argument("player", StringArgumentType.word())
                                    .suggests((context, builder) -> {
                                        suggest(builder, HearthCommandLogic.friendNames());
                                        return builder.buildFuture();
                                    })
                                    .executes(context -> {
                                        HearthCommandLogic.msg(StringArgumentType.getString(context, "player"), null);
                                        return 1;
                                    })
                                    .then(ClientCommands.argument("message", StringArgumentType.greedyString())
                                            .executes(context -> {
                                                HearthCommandLogic.msg(StringArgumentType.getString(context, "player"),
                                                        StringArgumentType.getString(context, "message"));
                                                return 1;
                                            }))))
                    .then(ClientCommands.literal("groupchat")
                            .then(ClientCommands.argument("group", StringArgumentType.greedyString())
                                    .suggests((context, builder) -> {
                                        suggest(builder, HearthCommandLogic.groupNames());
                                        return builder.buildFuture();
                                    })
                                    .executes(context -> {
                                        HearthCommandLogic.groupChat(StringArgumentType.getString(context, "group"));
                                        return 1;
                                    })))
                    //#hider
                    .then(ClientCommands.literal("hider")
                            .executes(context -> {
                                for (List<ChatPiece> line : caldoris.hearth.hiding.HidingDiagnostics.hiderLines()) {
                                    Platform.get().chatPieces(line);
                                }
                                return 1;
                            }))
                    //#end
                    .then(ClientCommands.literal("open")
                            .then(ClientCommands.literal("guild")
                                    .executes(context -> {
                                        HearthCommandLogic.open("guild", null);
                                        return 1;
                                    }))
                            .then(ClientCommands.literal("group")
                                    .then(ClientCommands.argument("id", StringArgumentType.word())
                                            .executes(context -> {
                                                HearthCommandLogic.open("group", StringArgumentType.getString(context, "id"));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("screenshot")
                                    .then(ClientCommands.argument("name", StringArgumentType.word())
                                            .executes(context -> {
                                                HearthCommandLogic.open("screenshot", StringArgumentType.getString(context, "name"));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("dm")
                                    .then(ClientCommands.argument("uuid", StringArgumentType.word())
                                            .executes(context -> {
                                                HearthCommandLogic.open("dm", StringArgumentType.getString(context, "uuid"));
                                                return 1;
                                            })))));

            dispatcher.register(ClientCommands.literal("hearthdiag")
                    .executes(context -> {
                        caldoris.hearth.social.Diagnostics.start();
                        return 1;
                    }));
        });

        net.minecraft.client.KeyMapping openKey = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(
                new net.minecraft.client.KeyMapping("key.hearth.open", com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,
                        com.mojang.blaze3d.platform.InputConstants.KEY_K, net.minecraft.client.KeyMapping.Category.register(
                                net.minecraft.resources.Identifier.fromNamespaceAndPath("hearth", "hearth"))));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.consumeClick()) {
                requestOpen(null, null);
            }
            caldoris.hearth.client.GuiCursor.tick();
            caldoris.hearth.client.ScreenshotWatcher.tick();
            String[] open = pendingOpen;
            if (open != null) {
                pendingOpen = null;
                if ("screenshot".equals(open[0])) {
                    caldoris.hearth.client.screen.ScreenshotEditorScreen.openFromChat(open[1]);
                } else {
                    client.setScreenAndShow(new caldoris.hearth.client.screen.SocialScreen(null, open[0], open[1]));
                }
            }
        });

        ClientSendMessageEvents.ALLOW_CHAT.register(message -> !SocialService.get().interceptOutgoingChatIfLocked(message));
    }

    private static void printHelp() {
        for (String line : HearthCommandLogic.helpLines()) {
            Platform.get().chatLine(line);
        }
    }
}
