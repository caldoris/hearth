package caldoris.hearth;

import caldoris.hearth.command.HearthCommands;
import caldoris.hearth.hosting.HostingWatcher;
//#hider
import caldoris.hearth.modtools.ModHider;
//#end
import caldoris.hearth.platform.FabricPlatform;
import caldoris.hearth.platform.Platform;
import caldoris.hearth.social.SocialService;
import net.fabricmc.api.ClientModInitializer;

public class HearthClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Platform.install(new FabricPlatform());
        System.setProperty("jdk.httpclient.keepalive.timeout", "600");
        HearthCommands.register();
        new HostingWatcher().register();
        caldoris.hearth.hosting.JoinWatcher.register();
        //#hider
        caldoris.hearth.hiding.HidingBootstrap.init();
        //#end
        //#hider
        ModHider.get().register();
        //#end
        SocialService.get().start();
    }
}
