package caldoris.hearth.skin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState;
import caldoris.hearth.client.Textures;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class SkinModelRenderer {
    private static final String NAMESPACE = "hearth";

    private static final float SCALE_PER_BOX_PIXEL = 0.43F;
    private static final float MODEL_CENTER_HEIGHT = 1.0F;

    private record Loaded(Identifier textureId, Identifier capeTextureId, PlayerSkin skin) {
    }

    private static final Map<String, Loaded> LOADED = new HashMap<>();
    private static final Set<String> FAILED = new HashSet<>();

    private SkinModelRenderer() {
    }

    public static PlayerSkin skinFor(byte[] png, boolean slim) {
        return skinFor(png, slim, null);
    }

    public static PlayerSkin skinFor(byte[] png, boolean slim, byte[] capePng) {
        String key = UUID.nameUUIDFromBytes(png) + (slim ? "-slim" : "-wide")
                + (capePng == null ? "" : "-cape" + UUID.nameUUIDFromBytes(capePng));
        Loaded loaded = LOADED.get(key);
        if (loaded != null) {
            return loaded.skin();
        }
        if (FAILED.contains(key)) {
            return null;
        }
        try {
            NativeImage image = NativeImage.read(NativeImage.Format.RGBA, new ByteArrayInputStream(toGameReadyPng(png)));
            Identifier id = Identifier.fromNamespaceAndPath(NAMESPACE, "skin/" + key);
            Textures.register(id, "Hearth skin " + key, image, false);

            Identifier capeId = null;
            if (capePng != null) {
                try {
                    NativeImage capeImage = NativeImage.read(NativeImage.Format.RGBA, new ByteArrayInputStream(capePng));
                    capeId = Identifier.fromNamespaceAndPath(NAMESPACE, "cape/" + key);
                    Textures.register(capeId, "Hearth cape " + key, capeImage, false);
                } catch (IOException | RuntimeException e) {
                    capeId = null;
                    System.err.println("[Hearth] Couldn't load a cape texture for the 3D preview: " + e);
                }
            }

            PlayerSkin skin = new PlayerSkin(asset(id), capeId == null ? null : asset(capeId), null,
                    slim ? PlayerModelType.SLIM : PlayerModelType.WIDE, false);
            LOADED.put(key, new Loaded(id, capeId, skin));
            return skin;
        } catch (IOException | RuntimeException e) {
            FAILED.add(key);
            System.err.println("[Hearth] Couldn't load a skin texture for the 3D preview: " + e);
            return null;
        }
    }

    public static void releaseAll() {
        for (Loaded loaded : LOADED.values()) {
            try {
                Minecraft.getInstance().getTextureManager().release(loaded.textureId());
                if (loaded.capeTextureId() != null) {
                    Minecraft.getInstance().getTextureManager().release(loaded.capeTextureId());
                }
            } catch (RuntimeException ignored) {
            }
        }
        LOADED.clear();
        FAILED.clear();
    }

    public static ClientAsset.Texture asset(Identifier id) {
        return new ClientAsset.Texture() {
            @Override
            public Identifier texturePath() {
                return id;
            }

            @Override
            public Identifier id() {
                return id;
            }
        };
    }

    public static boolean draw(GuiGraphicsExtractor graphics, byte[] png, boolean slim,
                               int x0, int y0, int x1, int y1, float bodyRotationDegrees, int lightLevel) {
        return draw(graphics, png, slim, null, x0, y0, x1, y1, bodyRotationDegrees, lightLevel);
    }

    public static boolean draw(GuiGraphicsExtractor graphics, byte[] png, boolean slim, byte[] capePng,
                               int x0, int y0, int x1, int y1, float bodyRotationDegrees, int lightLevel) {
        PlayerSkin skin = skinFor(png, slim, capePng);
        if (skin == null) {
            return false;
        }
        try {
            AvatarRenderState state = buildState(skin, bodyRotationDegrees, lightLevel);
            Quaternionf rotation = new Quaternionf().rotationZ((float) Math.PI);
            Vector3f translation = new Vector3f(0.0F, MODEL_CENTER_HEIGHT, 0.0F);
            float scale = (y1 - y0) * SCALE_PER_BOX_PIXEL;

            graphics.enableScissor(x0, y0, x1, y1);
            GuiEntityRenderState entity = new GuiEntityRenderState(state, translation, rotation, null,
                    x0, y0, x1, y1, scale, graphics.scissorStack.peek());
            graphics.guiRenderState.addPicturesInPictureState(entity);
            graphics.disableScissor();
            return true;
        } catch (RuntimeException e) {
            System.err.println("[Hearth] Couldn't draw a 3D skin model: " + e);
            return false;
        }
    }

    public static boolean drawElytra(GuiGraphicsExtractor graphics, byte[] png, boolean slim, byte[] capePng,
                                     int x0, int y0, int x1, int y1, float bodyRotationDegrees, int lightLevel) {
        PlayerSkin skin = skinFor(png, slim, capePng);
        if (skin == null) {
            return false;
        }
        try {
            PlayerSkin winged = skin.cape() == null ? skin
                    : new PlayerSkin(skin.body(), skin.cape(), skin.cape(), skin.model(), skin.secure());
            AvatarRenderState state = buildState(winged, bodyRotationDegrees, lightLevel);
            state.getClass().getField("chestEquipment").set(state,
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ELYTRA));
            state.getClass().getField("elytraRotX").setFloat(state, 0.2617994F);
            state.getClass().getField("elytraRotZ").setFloat(state, -0.2617994F);
            Quaternionf rotation = new Quaternionf().rotationZ((float) Math.PI);
            Vector3f translation = new Vector3f(0.0F, MODEL_CENTER_HEIGHT, 0.0F);
            graphics.enableScissor(x0, y0, x1, y1);
            GuiEntityRenderState entity = new GuiEntityRenderState(state, translation, rotation, null,
                    x0, y0, x1, y1, (y1 - y0) * SCALE_PER_BOX_PIXEL, graphics.scissorStack.peek());
            graphics.guiRenderState.addPicturesInPictureState(entity);
            graphics.disableScissor();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static AvatarRenderState buildState(PlayerSkin skin, float bodyRotationDegrees, int lightLevel) {
        AvatarRenderState state = new AvatarRenderState();
        state.id = 0;
        state.ageInTicks = (System.nanoTime() / 50_000_000L) % 100_000L;
        state.boundingBoxWidth = 0.6F;
        state.boundingBoxHeight = 1.8F;
        state.eyeHeight = 1.62F;
        state.isInvisible = false;
        state.isDiscrete = false;
        state.displayFireAnimation = false;
        state.bodyRot = bodyRotationDegrees;
        state.yRot = 0.0F;
        state.xRot = 0.0F;
        state.deathTime = 0.0F;
        state.walkAnimationPos = 0.0F;
        state.walkAnimationSpeed = 0.0F;
        state.scale = 1.0F;
        state.ageScale = 1.0F;
        state.isUpsideDown = false;
        state.isFullyFrozen = false;
        state.isBaby = false;
        state.isInWater = false;
        state.isAutoSpinAttack = false;
        state.hasRedOverlay = false;
        state.isInvisibleToPlayer = false;
        state.outlineColor = 0;
        state.shadowPieces.clear();
        int level = Math.max(0, Math.min(15, lightLevel));
        state.lightCoords = (level << 4) | (level << 20);
        state.bedOrientation = null;
        state.nameTag = null;
        state.scoreText = null;
        state.pose = Pose.STANDING;
        state.swimAmount = 0.0F;
        state.attackTime = 0.0F;
        state.speedValue = 1.0F;
        state.maxCrossbowChargeDuration = 0.0F;
        state.ticksUsingItem = 0;
        state.isCrouching = false;
        state.isFallFlying = false;
        state.isVisuallySwimming = false;
        state.isPassenger = false;
        state.isUsingItem = false;
        state.elytraRotX = 0.0F;
        state.elytraRotY = 0.0F;
        state.elytraRotZ = 0.0F;
        state.isSpectator = false;
        state.arrowCount = 0;
        state.stingerCount = 0;
        state.fallFlyingTimeInTicks = 0.0F;
        state.shouldApplyFlyingYRot = false;
        state.flyingYRot = 0.0F;
        state.parrotOnLeftShoulder = null;
        state.parrotOnRightShoulder = null;
        state.skin = skin;
        state.showHat = true;
        state.showJacket = true;
        state.showLeftPants = true;
        state.showRightPants = true;
        state.showLeftSleeve = true;
        state.showRightSleeve = true;
        state.showCape = skin.cape() != null;
        return state;
    }

    private static byte[] toGameReadyPng(byte[] png) throws IOException {
        BufferedImage source = ImageIO.read(new ByteArrayInputStream(png));
        if (source == null) {
            throw new IOException("unreadable skin image");
        }
        BufferedImage out = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < Math.min(source.getHeight(), 64); y++) {
            for (int x = 0; x < Math.min(source.getWidth(), 64); x++) {
                out.setRGB(x, y, source.getRGB(x, y));
            }
        }
        if (source.getHeight() == 32) {
            int[][] mirrored = {
                    {4, 16, 16, 32, 4, 4}, {8, 16, 16, 32, 4, 4}, {0, 20, 24, 32, 4, 12}, {4, 20, 16, 32, 4, 12},
                    {8, 20, 8, 32, 4, 12}, {12, 20, 16, 32, 4, 12}, {44, 16, -8, 32, 4, 4}, {48, 16, -8, 32, 4, 4},
                    {40, 20, 0, 32, 4, 12}, {44, 20, -8, 32, 4, 12}, {48, 20, -16, 32, 4, 12}, {52, 20, -8, 32, 4, 12}};
            for (int[] c : mirrored) {
                for (int dy = 0; dy < c[5]; dy++) {
                    for (int dx = 0; dx < c[4]; dx++) {
                        out.setRGB(c[0] + c[2] + dx, c[1] + c[3] + dy, out.getRGB(c[0] + (c[4] - 1 - dx), c[1] + dy));
                    }
                }
            }
        }
        makeOpaque(out, 0, 0, 32, 16);
        makeOpaque(out, 0, 16, 64, 32);
        makeOpaque(out, 16, 48, 48, 64);

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(out, "png", bytes);
        return bytes.toByteArray();
    }

    private static void makeOpaque(BufferedImage image, int x0, int y0, int x1, int y1) {
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                image.setRGB(x, y, image.getRGB(x, y) | 0xFF000000);
            }
        }
    }
}
