package caldoris.hearth.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;

import java.util.HashMap;
import java.util.Map;

public final class PixelIcons {
    private static final Map<String, String[]> ICONS = new HashMap<>();

    static {
        ICONS.put("Fine tune", new String[]{
                "....#",
                "...##",
                "..###",
                ".####",
                "#####",
                ".####",
                "..###",
                "...##",
                "....#"});
        ICONS.put("Hide fine tune", new String[]{
                "#....",
                "##...",
                "###..",
                "####.",
                "#####",
                "####.",
                "###..",
                "##...",
                "#...."});
        ICONS.put("Pen", new String[]{
                ".........+##",
                "........#++.",
                ".......+##+.",
                "......#++#..",
                ".....###+...",
                "....####....",
                "...####.....",
                "..####......",
                "..###.......",
                "..##........",
                "............",
                "............"});
        ICONS.put("Erase", new String[]{
                "......#####.",
                ".....#####..",
                "....#####...",
                "...+++++....",
                "..+++++.....",
                ".+++++......",
                "............",
                "############"});
        ICONS.put("Fill", new String[]{
                "...#####....",
                "..#.....#...",
                ".#.......#..",
                ".#.......#..",
                "###########.",
                ".#########..",
                ".#+++++++#..",
                ".#+++++++#.#",
                "..#+++++#..#",
                "..#+++++#...",
                "...#####...."});
        ICONS.put("Pick", new String[]{
                "........##..",
                ".......####.",
                ".......####.",
                "......####..",
                ".....#####..",
                "....###.....",
                "...###......",
                "..###.......",
                ".###........",
                ".##.........",
                ".#.........."});
        ICONS.put("Select", new String[]{
                "#.#.#.#.#..",
                "...........",
                "#.......#..",
                "....#......",
                "#...##..#..",
                "....###....",
                "#...####...",
                "....#####..",
                "#.#.###....",
                "....#.##...",
                "......##..."});
        ICONS.put("Undo", new String[]{
                "..#.......",
                ".##.......",
                "#########.",
                ".##....###",
                "..#.....##",
                "........##",
                ".......###",
                "..######..",
                ".........."});
        ICONS.put("Redo", new String[]{
                ".......#..",
                ".......##.",
                ".#########",
                "###....##.",
                "##.....#..",
                "##........",
                "###.......",
                "..######..",
                ".........."});
        ICONS.put("Line", new String[]{
                ".........##",
                "........##.",
                ".......##..",
                "......##...",
                ".....##....",
                "....##.....",
                "...##......",
                "..##.......",
                ".##........",
                "##........."});
        ICONS.put("Box", new String[]{
                "###########",
                "#.........#",
                "#.........#",
                "#.........#",
                "#.........#",
                "#.........#",
                "#.........#",
                "#.........#",
                "###########"});
        ICONS.put("Circle", new String[]{
                "...#####...",
                ".##.....##.",
                ".#.......#.",
                "#.........#",
                "#.........#",
                "#.........#",
                "#.........#",
                "#.........#",
                ".#.......#.",
                ".##.....##.",
                "...#####..."});
        ICONS.put("Text", new String[]{
                "###########",
                "###########",
                "....###....",
                "....###....",
                "....###....",
                "....###....",
                "....###....",
                "....###....",
                "....###...."});
        ICONS.put("Crop", new String[]{
                "..#........",
                "..#........",
                "###########",
                "..#.....#..",
                "..#.....#..",
                "..#.....#..",
                "..#.....#..",
                "..#.....#..",
                "#########..",
                "........#..",
                "........#.."});
    }

    private PixelIcons() {
    }

    public static void draw(GuiGraphicsExtractor g, Button b, String name) {
        String[] pic = ICONS.get(name);
        if (pic == null) {
            return;
        }
        int color = b.active ? 0xFFFFFFFF : 0xFF8C8C8C;
        int soft = 0xFF000000
                | ((int) (((color >> 16) & 255) * 0.65) << 16)
                | ((int) (((color >> 8) & 255) * 0.65) << 8)
                | (int) ((color & 255) * 0.65);
        int minX = Integer.MAX_VALUE;
        int maxX = -1;
        int minY = Integer.MAX_VALUE;
        int maxY = -1;
        for (int r = 0; r < pic.length; r++) {
            for (int c = 0; c < pic[r].length(); c++) {
                char ch = pic[r].charAt(c);
                if (ch == '#' || ch == '+') {
                    minX = Math.min(minX, c);
                    maxX = Math.max(maxX, c);
                    minY = Math.min(minY, r);
                    maxY = Math.max(maxY, r);
                }
            }
        }
        if (maxX < 0) {
            return;
        }
        int ox = b.getX() + (b.getWidth() - (maxX - minX + 1)) / 2 - minX;
        int oy = b.getY() + (b.getHeight() - (maxY - minY + 1)) / 2 - minY;
        for (int r = 0; r < pic.length; r++) {
            for (int c = 0; c < pic[r].length(); c++) {
                char ch = pic[r].charAt(c);
                if (ch == '#' || ch == '+') {
                    g.fill(ox + c, oy + r, ox + c + 1, oy + r + 1, ch == '#' ? color : soft);
                }
            }
        }
    }
}
