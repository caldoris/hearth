package caldoris.hearth.cape;

import caldoris.hearth.platform.Platform;
import caldoris.hearth.social.SocialService;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CapeShelf {
    public static final int LIMIT = 50;
    public static final String[] VANILLA = {
            "Avalanche", "Cold Shoulder", "Winter Wings", "Pounce", "Snow Golem", "Twisted",
            "Hero", "Aurora", "Builder", "Crafter", "Moonlight Trail", "Zombie Horse",
            "Copper", "Common", "Yearn", "Menace", "Home", "Mojang Office",
            "Minecraft Experience", "MCC 15th Year", "Follower's", "Purple Heart", "15th Anniversary", "Cherry Blossom",
            "Oxeye", "Vanilla", "Valentine", "Mojang Studios", "Migrator", "Birthday",
            "Pan", "Founder's", "Turtle", "MINECON 2016", "Prismarine", "Cobalt",
            "Realms MapMaker", "Blueprint", "Mojang", "MINECON 2015", "Spade", "Moderator",
            "Scrolls Champion", "MINECON 2013", "MINECON 2012", "Translator", "MINECON 2011", "Snowman",
            "dB", "Millionth Customer", "Bacon", "Classic Mojang"};
    private static final Pattern TEXTURE = Pattern.compile("textures\\.minecraft\\.net/texture/([0-9a-f]{50,64})");

    private CapeShelf() {
    }

    public static final class Saved {
        public final String id;
        public final String name;
        public final byte[] png;

        private Saved(String id, String name, byte[] png) {
            this.id = id;
            this.name = name;
            this.png = png;
        }
    }

    public static List<Saved> list() throws IOException, InterruptedException {
        List<Saved> saved = new ArrayList<>();
        String json = SocialService.get().capeLibrary();
        if (json == null || json.trim().equals("null")) {
            return saved;
        }
        for (Map.Entry<String, JsonElement> entry : new JsonParser().parse(json).getAsJsonObject().entrySet()) {
            try {
                JsonObject cape = entry.getValue().getAsJsonObject();
                saved.add(new Saved(entry.getKey(), cape.get("name").getAsString(),
                        Base64.getDecoder().decode(cape.get("png").getAsString())));
            } catch (RuntimeException ignored) {
            }
        }
        saved.sort((a, b) -> a.id.compareTo(b.id));
        return saved;
    }

    public static void save(String name, byte[] png) throws IOException, InterruptedException {
        List<Saved> saved = list();
        String id = Long.toString(System.currentTimeMillis());
        for (Saved cape : saved) {
            if (cape.name.equalsIgnoreCase(name)) {
                id = cape.id;
            }
        }
        if (saved.size() >= LIMIT) {
            throw new IOException("Your cape library is full");
        }
        JsonObject cape = new JsonObject();
        cape.addProperty("name", name);
        cape.addProperty("png", Base64.getEncoder().encodeToString(png));
        SocialService.get().putLibraryCape(id, cape.toString());
    }

    public static void rename(String id, String name, byte[] png) throws IOException, InterruptedException {
        JsonObject cape = new JsonObject();
        cape.addProperty("name", name);
        cape.addProperty("png", Base64.getEncoder().encodeToString(png));
        SocialService.get().putLibraryCape(id, cape.toString());
    }

    public static void delete(String id) throws IOException, InterruptedException {
        SocialService.get().putLibraryCape(id, null);
    }

    public static byte[] vanilla(String name) throws IOException, InterruptedException {
        Path file = Platform.get().configDir().resolve("hearth").resolve("vanilla-capes")
                .resolve(name.replaceAll("[^A-Za-z0-9]", "_") + ".png");
        if (Files.exists(file)) {
            return Files.readAllBytes(file);
        }
        String page = URLEncoder.encode((name + " Cape").replace(' ', '_'), "UTF-8");
        byte[] html = Capes.download("https://minecraft.wiki/w/" + page);
        if (html == null) {
            return null;
        }
        Matcher found = TEXTURE.matcher(new String(html, StandardCharsets.UTF_8));
        if (!found.find()) {
            return null;
        }
        byte[] png = Capes.normalize(Capes.download("https://textures.minecraft.net/texture/" + found.group(1)), false);
        if (png != null) {
            Files.createDirectories(file.getParent());
            Files.write(file, png);
        }
        return png;
    }
}
