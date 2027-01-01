package caldoris.hearth.client.screen;

import caldoris.hearth.cape.CapeShelf;
import caldoris.hearth.cape.Capes;
import caldoris.hearth.client.HomeStyle;
import caldoris.hearth.identity.PlayerIdentity;
import caldoris.hearth.mixin.client.ScreenAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Arrays;

public final class CapeEditDialog extends Screen {
    private final Screen parent;
    private final String id;
    private final byte[] png;
    private final Runnable changed;
    private String name;
    private String status = "";

    public CapeEditDialog(Screen parent, String id, String name, byte[] png, Runnable changed) {
        super(Component.literal("Edit cape"));
        this.parent = parent;
        this.id = id;
        this.name = name;
        this.png = png;
        this.changed = changed;
    }

    private interface Task {
        void run() throws Exception;
    }

    private void act(Task task) {
        status = "Working...";
        Thread thread = new Thread(() -> {
            String problem = null;
            try {
                task.run();
            } catch (Exception e) {
                problem = "That didn't work: " + e.getMessage();
            }
            String said = problem;
            Minecraft.getInstance().execute(() -> {
                if (said != null) {
                    status = said;
                } else {
                    changed.run();
                    onClose();
                }
            });
        }, "hearth-cape-edit");
        thread.setDaemon(true);
        thread.start();
    }

    private void add(int x, int y, int w, String label, Runnable action) {
        ((ScreenAccessor) (Object) this).invokeAddRenderableWidget(
                Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, w, 20).build());
    }

    @Override
    protected void init() {
        int x = this.width / 2 - 100;
        int y = this.height / 2 - 40;
        EditBox box = new EditBox(this.font, x, y, 200, 20, Component.literal("Name"));
        box.setMaxLength(32);
        box.setValue(name);
        box.setResponder(text -> name = text.trim());
        ((ScreenAccessor) (Object) this).invokeAddRenderableOnly(HomeStyle.field(box));
        ((ScreenAccessor) (Object) this).invokeAddRenderableWidget(box);
        add(x, y + 26, 98, "Rename", () -> act(() -> {
            String called = name.isEmpty() ? "My cape" : name;
            if (id.startsWith("library:")) {
                CapeShelf.rename(id.substring("library:".length()), called, png);
            } else {
                CapeShelf.save(called, png);
            }
        }));
        add(x + 102, y + 26, 98, "Delete", () -> act(() -> {
            if (id.startsWith("library:")) {
                CapeShelf.delete(id.substring("library:".length()));
            }
            if (Arrays.equals(Capes.own(), png)) {
                Capes.publish(PlayerIdentity.localUuid(), null);
            }
        }));
        add(x, y + 50, 200, "Cancel", this::onClose);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        parent.extractRenderState(graphics, -1000, -1000, partialTick);
        CapeShelfScreen.above(graphics);
        graphics.fill(0, 0, this.width, this.height, 0xA0000000);
        int y = this.height / 2 - 62;
        graphics.text(this.font, "Edit Cape", (this.width - this.font.width("Edit Cape")) / 2, y + 8, 0xFFFFFFFF, true);
        if (!status.isEmpty()) {
            graphics.text(this.font, status, (this.width - this.font.width(status)) / 2, y + 110, HomeStyle.MUTED, false);
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreenAndShow(parent);
    }
}
