package caldoris.hearth.forge;

import caldoris.hearth.HearthConstants;
import caldoris.hearth.platform.ChatPiece;
import caldoris.hearth.social.HearthCommandLogic;
import caldoris.hearth.platform.Platform;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.BlockPos;
import net.minecraftforge.client.ClientCommandHandler;

import java.util.Collections;
import java.util.List;

public final class ForgeCommands {
    private ForgeCommands() {
    }

    public static void registerAll() {
        ClientCommandHandler.instance.registerCommand(new Hearth());
        ClientCommandHandler.instance.registerCommand(new Diag());
    }

    private static String joinArgs(String[] args, int from) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < args.length; i++) {
            if (i > from) {
                sb.append(' ');
            }
            sb.append(args[i]);
        }
        return sb.toString();
    }

    private static void line(final String text) {
        Platform.get().runOnClientThread(new Runnable() {
            @Override
            public void run() {
                Platform.get().chatLine(HearthConstants.CHAT_PREFIX + text);
            }
        });
    }

    private static void plain(final String text) {
        Platform.get().runOnClientThread(new Runnable() {
            @Override
            public void run() {
                Platform.get().chatLine(text);
            }
        });
    }

    private static void printHelp() {
        for (String text : HearthCommandLogic.helpLines()) {
            plain(text);
        }
    }

    private abstract static class Base extends CommandBase {
        @Override
        public int getRequiredPermissionLevel() {
            return 0;
        }

        @Override
        public boolean canCommandSenderUseCommand(ICommandSender sender) {
            return true;
        }
    }

    private static final class Hearth extends Base {
        private static final List<String> SUBCOMMANDS = java.util.Arrays.asList("guildchat", "reply", "msg", "groupchat",
                //#hider
                "hider",
                //#end
                "help");

        @Override
        public String getCommandName() {
            return "hearth";
        }

        @Override
        public String getCommandUsage(ICommandSender sender) {
            return "/hearth help";
        }

        @Override
        public void processCommand(ICommandSender sender, String[] args) throws CommandException {
            String sub = args.length == 0 ? "help" : args[0].toLowerCase();
            if (sub.equals("help")) {
                printHelp();
            } else if (sub.equals("guildchat")) {
                HearthCommandLogic.guildChat(args.length > 1 ? joinArgs(args, 1) : null);
            } else if (sub.equals("reply")) {
                if (args.length < 2) {
                    line("\u00a7eUsage: /hearth reply <message>");
                } else {
                    HearthCommandLogic.reply(joinArgs(args, 1));
                }
            } else if (sub.equals("msg")) {
                if (args.length < 2) {
                    line("\u00a7eUsage: /hearth msg <player> [message]");
                } else {
                    HearthCommandLogic.msg(args[1], args.length > 2 ? joinArgs(args, 2) : null);
                }
            } else if (sub.equals("groupchat")) {
                if (args.length < 2) {
                    line("\u00a7eUsage: /hearth groupchat <group> [message]");
                } else {
                    HearthCommandLogic.groupChat(joinArgs(args, 1));
                }
            //#hider
            } else if (sub.equals("hider")) {
                for (final List<ChatPiece> piecesOfLine : ForgeHiderReport.lines()) {
                    Platform.get().runOnClientThread(new Runnable() {
                        @Override
                        public void run() {
                            Platform.get().chatPieces(piecesOfLine);
                        }
                    });
                }
            //#end
            } else if (sub.equals("open") && args.length >= 2) {
                HearthCommandLogic.open(args[1].toLowerCase(), args.length > 2 ? args[2] : null);
            } else {
                line("\u00a7eUnknown subcommand. Try /hearth help");
            }
        }

        @Override
        public List<String> addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
            if (args.length == 1) {
                return getListOfStringsMatchingLastWord(args, SUBCOMMANDS);
            }
            if (args.length == 2 && args[0].equalsIgnoreCase("msg")) {
                return getListOfStringsMatchingLastWord(args, HearthCommandLogic.friendNames());
            }
            if (args[0].equalsIgnoreCase("groupchat")) {
                return getListOfStringsMatchingLastWord(args, HearthCommandLogic.groupNames());
            }
            return Collections.<String>emptyList();
        }
    }

    private static final class Diag extends Base {
        @Override
        public String getCommandName() {
            return "hearthdiag";
        }

        @Override
        public String getCommandUsage(ICommandSender sender) {
            return "/hearthdiag";
        }

        @Override
        public void processCommand(ICommandSender sender, String[] args) throws CommandException {
            caldoris.hearth.social.Diagnostics.start();
        }
    }
}
