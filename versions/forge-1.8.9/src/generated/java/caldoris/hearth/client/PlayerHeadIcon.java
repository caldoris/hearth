package caldoris.hearth.client;

import caldoris.hearth.backend.SocialModels.Presence;
import caldoris.hearth.compat.Minecraft;
import caldoris.hearth.compat.GuiGraphicsExtractor;
import caldoris.hearth.compat.Renderable;

import java.util.UUID;

public class PlayerHeadIcon implements Renderable {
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

    private int x;
    private int y;
    private final UUID uuid;
    private final String username;
    private final Presence presence;
    private final boolean isLeader;
    private boolean isAdmin;
    private final boolean showStatus;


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
        switch (presence) {
            case ONLINE: return 0xFF4CD137;
            case DO_NOT_DISTURB: return 0xFFE84118;
            case OFFLINE: return 0xFF808080;
        }
        throw new IllegalStateException("Unhandled: " + (presence));
    }

    private void tryDrawRealHead(GuiGraphicsExtractor graphics) {
        if (uuid == null) {
            return;
        }
        try {
            HeadSkins.drawFace(uuid, username, x, y, SIZE);
        } catch (RuntimeException e) {
        }
    }
}
