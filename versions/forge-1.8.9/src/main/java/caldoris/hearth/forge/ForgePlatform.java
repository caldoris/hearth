package caldoris.hearth.forge;

import caldoris.hearth.platform.Platform;
import caldoris.hearth.platform.ChatPiece;
import caldoris.hearth.social.UserSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.event.ClickEvent;
import net.minecraft.event.HoverEvent;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.ModContainer;
import org.lwjgl.opengl.Display;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class ForgePlatform extends Platform {
    private static final Set<String> BUILT_IN = new HashSet<String>();

    static {
        BUILT_IN.add("minecraft");
        BUILT_IN.add("mcp");
        BUILT_IN.add("fml");
        BUILT_IN.add("forge");
        BUILT_IN.add(HearthMod.MODID);
    }

    private static Minecraft mc() {
        return Minecraft.getMinecraft();
    }

    @Override
    public Path configDir() {
        return new File(mc().mcDataDir, "config").toPath();
    }

    @Override
    public boolean isLoggedIn() {
        return mc().getSession() != null && mc().getSession().getProfile() != null && mc().getSession().getProfile().getId() != null;
    }

    @Override
    public UUID userUuid() {
        return mc().getSession().getProfile().getId();
    }

    @Override
    public String username() {
        return mc().getSession().getUsername();
    }

    @Override
    public String accessToken() {
        return mc().getSession().getToken();
    }

    @Override
    public void runOnClientThread(Runnable task) {
        mc().addScheduledTask(task);
    }

    @Override
    public boolean isWindowActive() {
        return Display.isActive();
    }

    @Override
    public boolean inWorld() {
        return mc().thePlayer != null && mc().theWorld != null;
    }

    @Override
    public void chatLine(String legacyFormattedText) {
        if (mc().thePlayer != null) {
            mc().thePlayer.addChatMessage(new ChatComponentText(legacyFormattedText));
        }
    }

    @Override
    public void chatPieces(List<ChatPiece> pieces) {
        if (mc().thePlayer == null) {
            return;
        }
        IChatComponent line = new ChatComponentText("");
        for (ChatPiece piece : pieces) {
            ChatComponentText part = new ChatComponentText(piece.text);
            ChatStyle style = new ChatStyle();
            if (piece.hover != null) {
                style.setChatHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ChatComponentText(piece.hover)));
            }
            if (piece.command != null) {
                style.setChatClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, piece.command));
            }
            part.setChatStyle(style);
            line.appendSibling(part);
        }
        mc().thePlayer.addChatMessage(line);
    }

    @Override
    public void openHearth(String kind, String arg) {
        MenuHooks.requestOpen(kind, arg);
    }

    @Override
    public void toast(String title, String body) {
        ToastOverlay.show(title, body);
    }

    @Override
    public void playSound(UserSettings.Sound sound, float pitch, float volume) {
        String name;
        float pitchFactor = 1.0F;
        switch (sound) {
            case PLING: name = "note.pling"; break;
            case BELL: name = "note.harp"; pitchFactor = 1.6F; break;
            case CHURCH_BELL: name = "note.pling"; pitchFactor = 0.55F; break;
            case CHIME: name = "random.levelup"; break;
            case HARP: name = "note.harp"; break;
            case BIT: name = "note.hat"; break;
            case DING: name = "random.successful_hit"; break;
            case ANVIL: name = "random.anvil_land"; break;
            case LEVEL_UP: name = "random.levelup"; break;
            case POP: name = "random.pop"; break;
            case CLICK: name = "random.click"; break;
            case FLUTE: name = "note.harp"; pitchFactor = 1.3F; break;
            case XYLOPHONE: name = "note.pling"; pitchFactor = 1.5F; break;
            case COW_BELL: name = "note.bassattack"; break;
            case AMETHYST: name = "random.orb"; pitchFactor = 1.5F; break;
            case TOAST: name = "random.bow"; break;
            case VILLAGER: name = "mob.villager.yes"; break;
            default: name = "note.pling"; break;
        }
        final ResourceLocation location = new ResourceLocation(name);
        final float finalPitch = Math.max(0.5F, Math.min(2.0F, pitch * pitchFactor));
        final float total = Math.min(volume, 3.0F);
        runOnClientThread(new Runnable() {
            @Override
            public void run() {
                for (float left = total; left > 0.01F; left -= 1.0F) {
                    mc().getSoundHandler().playSound(new UiSound(location, finalPitch, Math.min(1.0F, left)));
                }
            }
        });
    }

    private static final class UiSound implements ISound {
        private final ResourceLocation location;
        private final float pitch;
        private final float volume;

        UiSound(ResourceLocation location, float pitch, float volume) {
            this.location = location;
            this.pitch = pitch;
            this.volume = volume;
        }

        @Override
        public ResourceLocation getSoundLocation() { return location; }

        @Override
        public boolean canRepeat() { return false; }

        @Override
        public int getRepeatDelay() { return 0; }

        @Override
        public float getVolume() { return volume; }

        @Override
        public float getPitch() { return pitch; }

        @Override
        public float getXPosF() { return 0.0F; }

        @Override
        public float getYPosF() { return 0.0F; }

        @Override
        public float getZPosF() { return 0.0F; }

        @Override
        public AttenuationType getAttenuationType() { return AttenuationType.NONE; }
    }

    //#hider
    @Override
    public void applyHiding() {
        caldoris.hearth.modtools.ModHider.get().applyHiding();
    }

    @Override
    public boolean hasModHider() {
        return true;
    }
    //#end

    @Override
    public List<String> hostedModEntries() {
        List<String> entries = new ArrayList<String>();
        for (ModContainer mod : Loader.instance().getActiveModList()) {
            if (!BUILT_IN.contains(mod.getModId().toLowerCase())) {
                entries.add(mod.getModId() + "|" + mod.getName());
            }
        }
        return entries;
    }

    @Override
    public List<String> missingMods(List<String> hostEntries) {
        Set<String> have = new HashSet<String>();
        for (ModContainer mod : Loader.instance().getActiveModList()) {
            have.add(mod.getModId().toLowerCase());
        }
        List<String> missing = new ArrayList<String>();
        for (String entry : hostEntries) {
            int bar = entry.indexOf('|');
            String id = (bar < 0 ? entry : entry.substring(0, bar)).toLowerCase();
            if (!have.contains(id) && !BUILT_IN.contains(id)) {
                missing.add(bar < 0 ? entry : entry.substring(bar + 1));
            }
        }
        return missing;
    }
}
