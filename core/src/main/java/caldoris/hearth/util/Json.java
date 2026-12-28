package caldoris.hearth.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Json {
    private Json() {
    }

    @SuppressWarnings("deprecation")
    public static JsonElement parse(String json) {
        return new JsonParser().parse(json);
    }

    public static Set<String> keys(JsonObject object) {
        Set<String> keys = new LinkedHashSet<String>();
        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            keys.add(entry.getKey());
        }
        return keys;
    }

    public static Map<String, JsonElement> asMap(JsonObject object) {
        Map<String, JsonElement> map = new LinkedHashMap<String, JsonElement>();
        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            map.put(entry.getKey(), entry.getValue());
        }
        return map;
    }

    public static JsonObject deepCopy(JsonObject object) {
        return parse(object.toString()).getAsJsonObject();
    }

    public static List<JsonElement> toList(com.google.gson.JsonArray array) {
        List<JsonElement> out = new ArrayList<JsonElement>();
        for (JsonElement element : array) {
            out.add(element);
        }
        return out;
    }
}
