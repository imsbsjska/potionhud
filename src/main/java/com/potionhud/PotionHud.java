package com.potionhud;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class PotionHud implements ClientModInitializer {
    private static final int ENTRY_HEIGHT = 23;
    private static final int SPACING = 3;
    private final Path config = FabricLoader.getInstance().getConfigDir().resolve("potionhud.txt");

    private int x = 5, y = 30, width, height;
    private int grabX, grabY;
    private boolean dragging, wasDown;

    @Override
    public void onInitializeClient() {
        load();
        HudElementRegistry.attachElementAfter(VanillaHudElements.MOB_EFFECTS,
                Identifier.fromNamespaceAndPath("potionhud", "effects"),
                (graphics, delta) -> render(graphics));
    }

    private void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        List<MobEffectInstance> effects = new ArrayList<>(mc.player.getActiveEffects());
        if (effects.isEmpty()) {
            stopDragging();
            return;
        }
        // longest first, infinite effects on top
        effects.sort(Comparator.comparingInt((MobEffectInstance e) ->
                e.isInfiniteDuration() ? Integer.MAX_VALUE : e.getDuration()).reversed());

        handleDrag(mc, g);

        Font font = mc.font;
        int currentY = y;
        int maxWidth = 0;

        for (MobEffectInstance instance : effects) {
            MobEffect effect = instance.getEffect().value();
            String name = effect.getDisplayName().getString();
            String lvl = String.valueOf(instance.getAmplifier() + 1);
            String duration = MobEffectUtil.formatDuration(instance, 1.0F,
                    mc.level.tickRateManager().tickrate()).getString();

            int iconSize = ENTRY_HEIGHT - 6;
            int infoWidth = font.width(name) + font.width("lvl") + font.width(lvl) + 20;
            int timerWidth = font.width(duration) + 12;
            int totalWidth = 3 + iconSize + 3 + infoWidth + 3 + timerWidth + 3;
            maxWidth = Math.max(maxWidth, totalWidth);

            int inner = 0xDC2D2D2D;
            rounded(g, x, currentY, totalWidth, ENTRY_HEIGHT, 0xB4141414);

            int iconX = x + 3;
            int boxY = currentY + 3;
            rounded(g, iconX, boxY, iconSize, iconSize, 0x2DFFFFFF);
            g.blitSprite(RenderPipelines.GUI_TEXTURED, Hud.getMobEffectSprite(instance.getEffect()),
                    iconX + 2, boxY + 2, iconSize - 4, iconSize - 4);

            int textY = currentY + 8;
            int infoX = iconX + iconSize + 3;
            rounded(g, infoX, boxY, infoWidth, iconSize, inner);
            g.text(font, name, infoX + 5, textY, effect.isBeneficial() ? 0xFFFFFFFF : 0xFFFF5A5A, false);

            int lvlX = infoX + infoWidth - font.width(lvl) - font.width("lvl") - 7;
            g.text(font, "lvl", lvlX, textY, 0xFFA0A0A0, false);
            g.text(font, lvl, lvlX + font.width("lvl") + 2, textY, 0xFFFFFFFF, false);

            int timerX = infoX + infoWidth + 3;
            rounded(g, timerX, boxY, timerWidth, iconSize, inner);
            g.text(font, duration, timerX + 6, textY, 0xFFA0BEFF, false);

            currentY += ENTRY_HEIGHT + SPACING;
        }

        width = maxWidth;
        height = currentY - y;
    }

    /** Rectangle with 2px rounded corners. */
    private static void rounded(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x + 2, y, x + w - 2, y + 1, color);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, color);
        g.fill(x, y + 2, x + w, y + h - 2, color);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
    }

    /** Open chat and drag the panel with the left mouse button. */
    private void handleDrag(Minecraft mc, GuiGraphicsExtractor g) {
        boolean down = GLFW.glfwGetMouseButton(mc.getWindow().handle(),
                GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        if (!(mc.gui.screen() instanceof ChatScreen)) {
            stopDragging();
            wasDown = down;
            return;
        }
        int mx = (int) mc.mouseHandler.getScaledXPos(mc.getWindow());
        int my = (int) mc.mouseHandler.getScaledYPos(mc.getWindow());

        if (down && !wasDown && mx >= x && mx <= x + width && my >= y && my <= y + height) {
            dragging = true;
            grabX = mx - x;
            grabY = my - y;
        }
        if (!down) stopDragging();
        if (dragging) {
            x = Math.clamp(mx - grabX, 0, Math.max(0, g.guiWidth() - width));
            y = Math.clamp(my - grabY, 0, Math.max(0, g.guiHeight() - height));
        }
        wasDown = down;
    }

    private void stopDragging() {
        if (!dragging) return;
        dragging = false;
        try {
            Files.writeString(config, x + " " + y);
        } catch (IOException e) {
            System.err.println("[potionhud] save failed: " + e);
        }
    }

    private void load() {
        try {
            if (!Files.exists(config)) return;
            String[] p = Files.readString(config).trim().split(" ");
            x = Integer.parseInt(p[0]);
            y = Integer.parseInt(p[1]);
        } catch (Exception e) {
            System.err.println("[potionhud] load failed: " + e);
        }
    }
}
