package com.mikiya.shabu.structure;

import com.mikiya.shabu.game.GameManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import org.jetbrains.annotations.Nullable;

/** Floating "Table N" text displays above each table. */
public final class RestaurantLabels {
    public static final String TAG = "mikiya_label";
    public static final double HEIGHT_ABOVE_POT = 2.3;

    private RestaurantLabels() {
    }

    public static Component defaultText(TableInfo info) {
        return Component.literal("Table " + info.number()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
    }

    /** Spawns a label for the table (does not store the UUID). */
    @Nullable
    public static Display.TextDisplay spawn(ServerLevel level, TableInfo info) {
        BlockPos pot = info.potPos();
        if (pot == null) {
            return null;
        }
        Display.TextDisplay display = EntityType.TEXT_DISPLAY.create(level);
        if (display == null) {
            return null;
        }
        display.setPos(pot.getX() + 0.5, pot.getY() + HEIGHT_ABOVE_POT, pot.getZ() + 0.5);
        display.addTag(TAG);
        display.addTag(TAG + "_" + info.number());
        applyText(display, defaultText(info), true);
        level.addFreshEntity(display);
        return display;
    }

    private static void applyText(Display.TextDisplay display, Component text, boolean initial) {
        CompoundTag tag = new CompoundTag();
        display.saveWithoutId(tag);
        String json = Component.Serializer.toJson(text);
        if (!initial && json.equals(tag.getString("text"))) {
            return;
        }
        tag.putString("text", json);
        tag.putString("billboard", "center");
        tag.putInt("line_width", 400);
        tag.putInt("background", 0x55000000);
        display.load(tag);
    }

    /** Updates the label text, respawning the display if it went missing (only when its chunk is loaded). */
    public static void setText(ServerLevel level, TableInfo info, Component text) {
        Entity existing = info.labelEntity() != null ? level.getEntity(info.labelEntity()) : null;
        if (existing instanceof Display.TextDisplay display) {
            applyText(display, text, false);
            return;
        }
        BlockPos pot = info.potPos();
        if (pot == null || !level.hasChunkAt(pot)) {
            return;
        }
        Display.TextDisplay display = spawn(level, info);
        if (display != null) {
            info.setLabelEntity(display.getUUID());
            applyText(display, text, false);
            GameManager.get(level.getServer()).markLayoutDirty();
        }
    }

    public static void reset(ServerLevel level, TableInfo info) {
        setText(level, info, defaultText(info));
    }
}
