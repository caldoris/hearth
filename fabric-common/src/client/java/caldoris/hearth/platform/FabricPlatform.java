package caldoris.hearth.platform;

import caldoris.hearth.client.ChatImages;
import caldoris.hearth.client.NotificationSounds;
import caldoris.hearth.client.ToastNotifier;
import caldoris.hearth.modtools.HostedMods;
//#hider
import caldoris.hearth.modtools.ModHider;
//#end
import caldoris.hearth.platform.ChatPiece;
import caldoris.hearth.social.UserSettings;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

public final class FabricPlatform extends Platform {
    @Override
    public Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public boolean isLoggedIn() {
        return Minecraft.getInstance().getUser() != null;
    }

    @Override
    public UUID userUuid() {
        return Minecraft.getInstance().getUser().getProfileId();
    }

    @Override
    public String username() {
        return Minecraft.getInstance().getUser().getName();
    }

    @Override
    public String accessToken() {
        return Minecraft.getInstance().getUser().getAccessToken();
    }

    @Override
    public void runOnClientThread(Runnable task) {
        Minecraft.getInstance().execute(task);
    }

    @Override
    public boolean isWindowActive() {
        return Minecraft.getInstance().isWindowActive();
    }

    @Override
    public boolean inWorld() {
        return Minecraft.getInstance().player != null;
    }

    @Override
    public void chatLine(String legacyFormattedText) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(Component.literal(legacyFormattedText));
        }
    }

    @Override
    public void chatPieces(List<ChatPiece> pieces) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        MutableComponent line = Component.empty();
        for (ChatPiece piece : pieces) {
            MutableComponent part = Component.literal(piece.text);
            if (piece.hover != null || piece.command != null) {
                part = part.withStyle(style -> {
                    if (piece.hover != null) {
                        style = style.withHoverEvent(new HoverEvent.ShowText(Component.literal(piece.hover)));
                    }
                    if (piece.command != null) {
                        style = style.withClickEvent(new ClickEvent.RunCommand(piece.command));
                    }
                    return style;
                });
            }
            line.append(part);
        }
        mc.player.sendSystemMessage(line);
    }

    @Override
    public void openHearth(String kind, String arg) {
        caldoris.hearth.command.HearthCommands.requestOpen(kind, arg);
    }

    @Override
    public void toast(String title, String body) {
        ToastNotifier.tryShow(title, body);
    }

    @Override
    public void playSound(UserSettings.Sound sound, float pitch, float volume) {
        NotificationSounds.play(sound, pitch, volume);
    }

    @Override
    public void picturesCleared() {
        ChatImages.releaseTextures();
    }

    @Override
    public List<String> hostedModEntries() {
        return HostedMods.entries();
    }

    @Override
    public List<String> missingMods(List<String> hostEntries) {
        return HostedMods.missing(hostEntries);
    }

    //#hider
    @Override
    public void applyHiding() {
        ModHider.get().applyHiding();
    }

    @Override
    public boolean hasModHider() {
        return true;
    }
    //#end
}
