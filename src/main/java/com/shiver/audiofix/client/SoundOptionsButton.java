package com.shiver.audiofix.client;

import com.shiver.audiofix.audio.AudioOutput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenOptionsSounds;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

public final class SoundOptionsButton {
    private final ClientAudioWatcher watcher;
    private OutputButton button;

    public SoundOptionsButton(ClientAudioWatcher watcher) {
        this.watcher = watcher;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onInit(GuiScreenEvent.InitGuiEvent.Post event) {
        if (!(event.getGui() instanceof GuiScreenOptionsSounds)) {
            return;
        }
        watcher.refreshDevices();
        GuiScreen gui = event.getGui();
        List<GuiButton> buttons = event.getButtonList();
        GuiButton done = null;
        int bottom = 0;
        for (GuiButton existing : buttons) {
            if (existing.id == 200) {
                done = existing;
            } else if (existing.visible) {
                bottom = Math.max(bottom, existing.y + existing.height);
            }
        }
        button = new OutputButton(gui.width / 2 - 155, bottom + 4);
        buttons.add(button);
        if (done != null) {
            done.y = Math.max(done.y, button.y + button.height + 4);
        }
        fitRows(buttons, gui.height);
    }

    private static void fitRows(List<GuiButton> buttons, int height) {
        TreeSet<Integer> positions = new TreeSet<>();
        int bottom = 0;
        for (GuiButton button : buttons) {
            if (button.visible) {
                positions.add(button.y);
                bottom = Math.max(bottom, button.y + button.height);
            }
        }
        if (bottom <= height - 6 || positions.size() < 2) {
            return;
        }
        List<Integer> rows = new ArrayList<>(positions);
        int spacing = Math.max(20, Math.min(24, (height - 56) / (rows.size() - 1)));
        for (GuiButton button : buttons) {
            if (button.visible) {
                button.y = 30 + rows.indexOf(button.y) * spacing;
            }
        }
    }

    @SubscribeEvent
    public void onClick(GuiScreenEvent.ActionPerformedEvent.Pre event) {
        if (event.getGui() instanceof GuiScreenOptionsSounds && event.getButton() == button) {
            event.setCanceled(true);
            watcher.selectNextDevice();
        }
    }

    @SubscribeEvent
    public void onDraw(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (!(event.getGui() instanceof GuiScreenOptionsSounds) || button == null) {
            return;
        }
        int x = event.getMouseX();
        int y = event.getMouseY();
        if (x >= button.x && x < button.x + button.width && y >= button.y && y < button.y + button.height) {
            event.getGui().drawHoveringText(Collections.singletonList(button.label()), x, y);
        }
    }

    private final class OutputButton extends GuiButton {
        OutputButton(int x, int y) {
            super(0xAF12, x, y, 310, 20, "");
        }

        String label() {
            String preferred = AudioOutput.preferredDevice();
            String output = preferred.isEmpty() ? I18n.format("audiofix.output.default") : preferred;
            String prefix = "OpenAL Soft on ";
            if (output.startsWith(prefix)) {
                output = output.substring(prefix.length());
            }
            if (!preferred.isEmpty() && !AudioOutput.isPreferredAvailable()) {
                output = I18n.format("audiofix.output.unavailable", output);
            }
            return I18n.format("audiofix.output", output);
        }

        @Override
        public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
            displayString = label();
            if (mc.fontRenderer.getStringWidth(displayString) > width - 12) {
                displayString = mc.fontRenderer.trimStringToWidth(displayString, width - 24) + "...";
            }
            enabled = watcher.isReady() && AudioOutput.canSelect();
            super.drawButton(mc, mouseX, mouseY, partialTicks);
        }
    }
}
