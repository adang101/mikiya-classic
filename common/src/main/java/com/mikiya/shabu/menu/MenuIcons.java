package com.mikiya.shabu.menu;

import com.mikiya.shabu.game.Sfx;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;

/** Helpers for server-side "button" chest menus whose icons must never leave the menu. */
final class MenuIcons {
    private MenuIcons() {
    }

    /** Non-italic coloured text (vanilla italicises item names and lore by default). */
    static MutableComponent text(String s, ChatFormatting... formats) {
        return Component.literal(s).withStyle(st -> st.withItalic(false)).withStyle(formats);
    }

    /** Legacy helper: plain white name, gray lore lines. */
    static ItemStack icon(Item item, String name, boolean selected, String... lore) {
        List<Component> lines = new java.util.ArrayList<>();
        for (String line : lore) {
            lines.add(text(line, ChatFormatting.GRAY));
        }
        return icon(item, text(name, ChatFormatting.WHITE), selected, lines);
    }

    /** Full control: a component name, coloured lore lines, optional enchant glint. */
    static ItemStack icon(Item item, Component name, boolean glint, List<Component> lore) {
        ItemStack stack = new ItemStack(item);
        stack.setHoverName(name);
        if (glint) {
            stack.enchant(Enchantments.UNBREAKING, 1);
        }
        // hide enchantments, attributes, dyes etc. so only our lore shows
        stack.hideTooltipPart(ItemStack.TooltipPart.ENCHANTMENTS);
        stack.hideTooltipPart(ItemStack.TooltipPart.MODIFIERS);
        stack.hideTooltipPart(ItemStack.TooltipPart.ADDITIONAL);
        CompoundTag display = stack.getOrCreateTagElement("display");
        ListTag list = new ListTag();
        for (Component line : lore) {
            list.add(StringTag.valueOf(Component.Serializer.toJson(line)));
        }
        if (!list.isEmpty()) {
            display.put("Lore", list);
        }
        return stack;
    }

    /** A decorative glass pane without a tooltip name. */
    static ItemStack pane(Item pane) {
        ItemStack stack = new ItemStack(pane);
        stack.setHoverName(Component.literal(" "));
        return stack;
    }

    static ItemStack border() {
        return pane(Items.BLACK_STAINED_GLASS_PANE);
    }

    /** Fills every slot with the border pane (call before placing the real icons). */
    static void fillBackground(Container container) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            container.setItem(i, border());
        }
    }

    /** A bar like "█████░░░░░" of {@code segments} blocks, filled by {@code frac}, coloured by the fraction. */
    static MutableComponent bar(float frac, int segments) {
        frac = Math.max(0f, Math.min(1f, frac));
        int filled = Math.round(frac * segments);
        ChatFormatting col = frac > 0.6f ? ChatFormatting.GREEN : frac > 0.3f ? ChatFormatting.YELLOW : ChatFormatting.RED;
        return text("█".repeat(filled), col).append(text("█".repeat(segments - filled), ChatFormatting.DARK_GRAY));
    }

    static ChatFormatting patienceColor(float frac) {
        return frac > 0.6f ? ChatFormatting.GREEN : frac > 0.3f ? ChatFormatting.YELLOW : ChatFormatting.RED;
    }

    /** Whether a click on an icon slot should act as a button press. */
    static boolean isButtonClick(ClickType type) {
        return type == ClickType.PICKUP || type == ClickType.QUICK_MOVE;
    }

    /** Re-syncs the client after it predicted a vanilla click that we overrode. */
    static void resync(AbstractContainerMenu menu, Player player) {
        menu.setCarried(ItemStack.EMPTY);
        menu.sendAllDataToRemote();
        menu.broadcastChanges();
    }

    // ---- UI sounds (server side; only to the clicking player)

    static void click(Player p) {
        if (p instanceof ServerPlayer sp) {
            Sfx.playTo(sp, Sfx.Cue.UI_CLICK, 0.8F, 1.0F);
        }
    }

    static void select(Player p) {
        if (p instanceof ServerPlayer sp) {
            Sfx.playTo(sp, Sfx.Cue.UI_CLICK, 0.9F, 1.25F);
        }
    }

    static void confirm(Player p) {
        if (p instanceof ServerPlayer sp) {
            Sfx.playTo(sp, Sfx.Cue.POS_BEEP, 0.8F, 1.0F);
        }
    }

    static void error(Player p) {
        if (p instanceof ServerPlayer sp) {
            Sfx.playTo(sp, Sfx.Cue.UI_ERROR, 0.8F, 1.0F);
        }
    }
}
