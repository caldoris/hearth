package caldoris.hearth.forge;

//#hider
import caldoris.hearth.modtools.ModHider;
//#end
import caldoris.hearth.platform.Platform;
import caldoris.hearth.social.SocialService;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;

@Mod(modid = HearthMod.MODID, name = "Hearth", version = HearthMod.VERSION, clientSideOnly = true,
        acceptedMinecraftVersions = "[1.8.9]", acceptableRemoteVersions = "*")
public class HearthMod {
    public static final String MODID = "hearth";
    public static final String VERSION = "1.1";

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        Platform.install(new ForgePlatform());

        ForgeCommands.registerAll();

        ToastOverlay overlay = new ToastOverlay();
        MinecraftForge.EVENT_BUS.register(overlay);
        FMLCommonHandler.instance().bus().register(overlay);
        MenuHooks menus = new MenuHooks();
        MinecraftForge.EVENT_BUS.register(menus);
        FMLCommonHandler.instance().bus().register(menus);
        MenuHooks.registerKey();
        ChatLock lock = new ChatLock();
        MinecraftForge.EVENT_BUS.register(lock);
        FMLCommonHandler.instance().bus().register(lock);
        //#hider
        ModHider.get().register();
        //#end
        //#hider
        HiderHook hider = new HiderHook();
        //#end
        //#hider
        MinecraftForge.EVENT_BUS.register(hider);
        //#end
        //#hider
        FMLCommonHandler.instance().bus().register(hider);
        //#end

        SocialService.get().start();
    }
}
