package caldoris.hearth.hiding;

import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public final class ChannelFilterTest {
    private static int failures;
    private static final Charset UTF_8 = Charset.forName("UTF-8");

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) {
            failures++;
        }
    }

    private static byte[] reg(String... names) {
        return ChannelFilter.joinChannels(Arrays.asList(names));
    }

    private static Set<String> ids(String... ids) {
        return new HashSet<String>(Arrays.asList(ids));
    }

    public static void main(String[] args) {
        check("brand round trip", "fml,forge".equals(ChannelFilter.decodeBrand(ChannelFilter.encodeBrand("fml,forge"))));
        check("brand vanilla bytes", Arrays.equals(ChannelFilter.encodeBrand("vanilla"), new byte[]{7, 'v', 'a', 'n', 'i', 'l', 'l', 'a'}));
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 300; i++) {
            longText.append('x');
        }
        check("brand 300 chars (2-byte VarInt)", longText.toString().equals(ChannelFilter.decodeBrand(ChannelFilter.encodeBrand(longText.toString()))));
        check("brand non-ASCII", "caf\u00e9".equals(ChannelFilter.decodeBrand(ChannelFilter.encodeBrand("caf\u00e9"))));
        check("brand malformed -> null", ChannelFilter.decodeBrand(new byte[]{9, 'a'}) == null && ChannelFilter.decodeBrand(new byte[0]) == null);

        check("matches the id itself", ChannelFilter.belongsTo("journeymap", "journeymap"));
        check("matches case-insensitively", ChannelFilter.belongsTo("JourneyMap", "journeymap"));
        check("matches id|suffix", ChannelFilter.belongsTo("journeymap|waypoints", "journeymap"));
        check("matches id:suffix and id_suffix", ChannelFilter.belongsTo("foo:bar", "foo") && ChannelFilter.belongsTo("foo_bar", "foo"));
        check("does not match a longer id", !ChannelFilter.belongsTo("foobar", "foo") && !ChannelFilter.belongsTo("foo-bar", "foo"));
        check("empty id matches nothing", !ChannelFilter.belongsTo("x", ""));

        check("FML|HS is protected", ChannelFilter.isProtected("FML|HS") && ChannelFilter.isProtected("FML|MP") && ChannelFilter.isProtected("MC|Brand"));
        check("mod channel is not protected", !ChannelFilter.isProtected("journeymap|x"));

        ChannelFilter.Registered r = ChannelFilter.filterRegister(reg("FML|HS", "journeymap|x", "BungeeCord", "foo"), ids("journeymap"), false);
        check("hidden mod's channel removed, rest kept in order", r.changed && !r.drop
                && Arrays.equals(r.payload, reg("FML|HS", "BungeeCord", "foo")) && r.removed.equals(Arrays.asList("journeymap|x")) && r.total == 4);
        r = ChannelFilter.filterRegister(reg("FML|HS", "foo"), ids("fml", "foo"), false);
        check("protected channel survives even if its id is 'hidden'", Arrays.equals(r.payload, reg("FML|HS")) && r.removed.equals(Arrays.asList("foo")));
        r = ChannelFilter.filterRegister(reg("BungeeCord", "foo"), ids("nothing"), false);
        check("nothing hidden matches -> unchanged", !r.changed && !r.drop && r.removed.isEmpty());
        r = ChannelFilter.filterRegister(reg("foo", "foo|a"), ids("foo"), false);
        check("everything removed -> packet dropped", r.drop && r.changed && r.removed.size() == 2);
        r = ChannelFilter.filterRegister(reg("FML|HS", "foo", "bar"), ids(), true);
        check("disguise -> dropped entirely, all names reported", r.drop && r.removed.equals(Arrays.asList("FML|HS", "foo", "bar")));
        r = ChannelFilter.filterRegister(new byte[0], ids("foo"), true);
        check("disguise with an empty list -> dropped, nothing reported", r.drop && !r.changed && r.removed.isEmpty());
        r = ChannelFilter.filterRegister("a\0\0b\0".getBytes(UTF_8), ids("a"), false);
        check("empty names and trailing zero bytes are ignored", Arrays.equals(r.payload, reg("b")) && r.total == 2);

        HideReport report = new HideReport(false, true, false);
        check("hook never attached is a problem", "the hook couldn't be attached to the connection".equals(report.problem(report.connectedAt())));
        report.markHooked();
        check("no problem right after connecting", report.problem(report.connectedAt() + 1000) == null);
        check("brand overdue is a problem", report.problem(report.connectedAt() + 16000) != null && report.problem(report.connectedAt() + 14000) == null);
        report.markBrand("fml,forge", "fml,forge", false);
        check("brand seen -> healthy", report.problem(report.connectedAt() + 60000) == null);
        HideReport quiet = new HideReport(false, false, false);
        check("hiding off -> never a problem", quiet.problem(quiet.connectedAt() + 60000) == null);
        HideReport local = new HideReport(true, true, true);
        check("single-player -> never a problem", local.problem(local.connectedAt() + 60000) == null);
        HideReport broken = new HideReport(false, true, false);
        broken.markHooked();
        broken.markError("boom");
        broken.markError("second");
        check("first error is kept and reported", "boom".equals(broken.problem(broken.connectedAt())));
        HideReport ended = new HideReport(false, true, false);
        ended.markHooked();
        ended.markClosed();
        check("connection closed before the brand -> not a hiding problem", ended.problem(ended.connectedAt() + 60000) == null);

        System.out.println(failures == 0 ? "HIDER RULES OK" : failures + " FAILED");
        if (failures != 0) {
            System.exit(1);
        }
    }
}
