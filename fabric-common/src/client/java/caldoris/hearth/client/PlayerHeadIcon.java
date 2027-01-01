package caldoris.hearth.client;

import caldoris.hearth.backend.SocialModels.Presence;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

public class PlayerHeadIcon implements Renderable {
    private static final Logger LOGGER = LoggerFactory.getLogger("hearth");
    private static final AtomicBoolean LOGGED_FAILURE = new AtomicBoolean(false);
    private static final int SIZE = 16;

    private static final int DOT_OVERHANG_ORIGIN = 4;
    private static final int[] DOT_OUTER_ROWS = {2, 4, 6, 6, 4, 2};
    private static final int[] DOT_INNER_ROWS = {2, 4, 4, 2};

    private static final int STAR_OVERHANG_ORIGIN = 3;
    private static final int STAR_COLOR = 0xFFFFD700;
    private static final String[] STAR_PIXELS = {
            "..#..",
            "..#..",
            "#####",
            ".###.",
            ".#.#.",
    };

    private static final String[] FACE_CLASS_CANDIDATES = {
            "net.minecraft.client.gui.PlayerFaceExtractor",
            "net.minecraft.client.gui.PlayerFaceRenderer",
            "net.minecraft.client.gui.components.PlayerFaceExtractor",
            "net.minecraft.client.gui.components.PlayerFaceRenderer",
            "net.minecraft.client.renderer.PlayerFaceExtractor",
            "net.minecraft.client.renderer.PlayerFaceRenderer",
    };

    private static Method faceMethod;
    private static boolean faceLookupDone;

    private int x;
    private int y;
    private final UUID uuid;
    private final String username;
    private final Presence presence;
    private final boolean isLeader;
    private boolean isAdmin;
    private final boolean showStatus;

    private ResolvableProfile profile;
    private boolean headFailed;

    public PlayerHeadIcon(int x, int y, UUID uuid, String username, Presence presence, boolean isLeader) {
        this(x, y, uuid, username, presence, isLeader, true);
    }

    public PlayerHeadIcon(int x, int y, UUID uuid, String username, Presence presence, boolean isLeader, boolean showStatus) {
        this.showStatus = showStatus;
        this.x = x;
        this.y = y;
        this.uuid = uuid;
        this.username = username;
        this.presence = presence;
        this.isLeader = isLeader;
    }

    public PlayerHeadIcon withAdmin(boolean admin) {
        this.isAdmin = admin;
        return this;
    }

    public void moveTo(int newX, int newY) {
        this.x = newX;
        this.y = newY;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        paint(graphics, mouseX, mouseY, partialTick);
    }

    public void paint(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(x, y, x + SIZE, y + SIZE, 0xFF555555);
        tryDrawRealHead(graphics);

        if (showStatus) {
            drawStatusDot(graphics, x + SIZE - DOT_OVERHANG_ORIGIN, y + SIZE - DOT_OVERHANG_ORIGIN, dotColor());
        }

        if (isLeader) {
            drawLeaderStar(graphics, x - STAR_OVERHANG_ORIGIN, y - STAR_OVERHANG_ORIGIN);
        } else if (isAdmin) {
            drawAdminGem(graphics, x - STAR_OVERHANG_ORIGIN, y - STAR_OVERHANG_ORIGIN);
        }
    }

    private static void drawStatusDot(GuiGraphicsExtractor graphics, int ox, int oy, int color) {
        drawRoundRows(graphics, ox, oy, DOT_OUTER_ROWS, 6, 0xFF000000);
        drawRoundRows(graphics, ox + 1, oy + 1, DOT_INNER_ROWS, 4, color);
    }

    private static void drawRoundRows(GuiGraphicsExtractor graphics, int left, int top, int[] rowWidths, int fullWidth, int color) {
        for (int row = 0; row < rowWidths.length; row++) {
            int w = rowWidths[row];
            int rowLeft = left + (fullWidth - w) / 2;
            graphics.fill(rowLeft, top + row, rowLeft + w, top + row + 1, color);
        }
    }

    private static void drawLeaderStar(GuiGraphicsExtractor graphics, int ox, int oy) {
        for (int row = 0; row < STAR_PIXELS.length; row++) {
            for (int col = 0; col < STAR_PIXELS[row].length(); col++) {
                if (STAR_PIXELS[row].charAt(col) == '#') {
                    int px = ox + 1 + col;
                    int py = oy + 1 + row;
                    graphics.fill(px - 1, py - 1, px + 2, py + 2, 0xFF000000);
                }
            }
        }
        for (int row = 0; row < STAR_PIXELS.length; row++) {
            for (int col = 0; col < STAR_PIXELS[row].length(); col++) {
                if (STAR_PIXELS[row].charAt(col) == '#') {
                    int px = ox + 1 + col;
                    int py = oy + 1 + row;
                    graphics.fill(px, py, px + 1, py + 1, STAR_COLOR);
                }
            }
        }
    }

    private static final String[] GEM_PIXELS = {
            "..#..",
            ".###.",
            "#####",
            ".###.",
            "..#.."};
    private static final int GEM_COLOR = 0xFF55E6FF;

    private static void drawAdminGem(GuiGraphicsExtractor graphics, int ox, int oy) {
        for (int row = 0; row < GEM_PIXELS.length; row++) {
            for (int col = 0; col < GEM_PIXELS[row].length(); col++) {
                if (GEM_PIXELS[row].charAt(col) == '#') {
                    int px = ox + 1 + col;
                    int py = oy + 1 + row;
                    graphics.fill(px - 1, py - 1, px + 2, py + 2, 0xFF000000);
                }
            }
        }
        for (int row = 0; row < GEM_PIXELS.length; row++) {
            for (int col = 0; col < GEM_PIXELS[row].length(); col++) {
                if (GEM_PIXELS[row].charAt(col) == '#') {
                    graphics.fill(ox + 1 + col, oy + 1 + row, ox + 2 + col, oy + 2 + row, GEM_COLOR);
                }
            }
        }
    }

    private int dotColor() {
        return switch (presence) {
            case ONLINE -> 0xFF4CD137;
            case DO_NOT_DISTURB -> 0xFFE84118;
            case OFFLINE -> 0xFF808080;
        };
    }

    private void tryDrawRealHead(GuiGraphicsExtractor graphics) {
        if (headFailed || uuid == null) {
            return;
        }
        try {
            Method draw = findFaceMethod(graphics);
            if (draw == null) {
                headFailed = true;
                return;
            }
            SkinState state = SKIN_STATES.computeIfAbsent(uuid, key -> new SkinState());
            if (state.profile == null) {
                state.profile = ResolvableProfile.createUnresolved(uuid);
            }
            PlayerSkin skin = Minecraft.getInstance()
                    .playerSkinRenderCache()
                    .getOrDefault(state.profile)
                    .playerSkin();
            long now = System.currentTimeMillis();
            if (!state.real) {
                if (!isDefaultSkin(skin)) {
                    state.real = true;
                } else if (now >= state.nextRetry) {
                    state.attempts++;
                    state.profile = state.attempts % 2 == 1 ? profileByName(username, uuid) : ResolvableProfile.createUnresolved(uuid);
                    state.nextRetry = now + Math.min(60_000L, 2_000L + 3_000L * state.attempts);
                }
            }
            draw.invoke(null, graphics, skin, x, y, SIZE);
        } catch (Throwable t) {
            headFailed = true;
            logOnce("Could not draw player head for " + username + " (" + uuid + ")", t);
        }
    }

    private static final java.util.Map<UUID, SkinState> SKIN_STATES = new java.util.concurrent.ConcurrentHashMap<>();

    private static final class SkinState {
        ResolvableProfile profile;
        boolean real;
        int attempts;
        long nextRetry;
    }

    private static ResolvableProfile profileByName(String name, UUID uuid) {
        try {
            if (name != null && !name.isBlank()) {
                return (ResolvableProfile) ResolvableProfile.class.getMethod("createUnresolved", String.class).invoke(null, name);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        return ResolvableProfile.createUnresolved(uuid);
    }

    private static boolean isDefaultSkin(PlayerSkin skin) {
        try {
            Class<?> defaults = Class.forName("net.minecraft.client.resources.DefaultPlayerSkin");
            Method get = defaults.getMethod("get", UUID.class);
            for (long i = 0; i < 9; i++) {
                if (skin.equals(get.invoke(null, new UUID(0L, i)))) {
                    return true;
                }
            }
            return false;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    private static synchronized Method findFaceMethod(GuiGraphicsExtractor graphics) {
        if (faceLookupDone) {
            return faceMethod;
        }
        faceLookupDone = true;

        for (String className : FACE_CLASS_CANDIDATES) {
            Class<?> cls;
            try {
                cls = Class.forName(className);
            } catch (ClassNotFoundException e) {
                continue;
            }
            for (Method m : cls.getDeclaredMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (Modifier.isStatic(m.getModifiers())
                        && p.length == 5
                        && p[0].isAssignableFrom(graphics.getClass())
                        && p[1] == PlayerSkin.class
                        && p[2] == int.class && p[3] == int.class && p[4] == int.class) {
                    m.setAccessible(true);
                    faceMethod = m;
                    LOGGER.info("Using {}#{} to draw player heads", className, m.getName());
                    return faceMethod;
                }
            }
            logOnce("Found " + className + " but no static (graphics, PlayerSkin, int, int, int) method in it", null);
        }
        if (faceMethod == null) {
            logOnce("Could not find a player-face drawing class (tried " + String.join(", ", FACE_CLASS_CANDIDATES)
                    + "); showing placeholder squares", null);
        }
        return faceMethod;
    }

    private static void logOnce(String message, Throwable t) {
        if (LOGGED_FAILURE.compareAndSet(false, true)) {
            if (t != null) {
                LOGGER.error(message + "; showing placeholder. Later failures are not logged.", t);
            } else {
                LOGGER.error(message);
            }
        }
    }
}
