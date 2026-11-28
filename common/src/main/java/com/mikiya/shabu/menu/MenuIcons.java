package com.mikiya.shabu.menu;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.ChatFormatting;

/** Helpers for server-side "button" chest menus whose icons must never leave the menu. */
final class MenuIcons {
    private MenuIcons() {
    }

    static ItemStack icon(net.minecraft.world.item.Item item, String name, boolean selected, String... lore) {
        ItemStack stack = new ItemStack(item);
        stack.setHoverName(Component.literal(name).withStyle(s -> s.withItalic(false)));
        if (selected) {
            stack.enchant(Enchantments.UNBREAKING, 1);
            stack.hideTooltipPart(net.minecraft.world.item.ItemStack.TooltipPart.ENCHANTMENTS);
        }
        net.minecraft.nbt.CompoundTag display = stack.getOrCreateTagElement("display");
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (String line : lore) {
            list.add(net.minecraft.nbt.StringTag.valueOf(
                    Component.Serializer.toJson(Component.literal(line).withStyle(s -> s.withItalic(false).withColor(ChatFormatting.GRAY)))));
        }
        if (!list.isEmpty()) {
            display.put("Lore", list);
        }
        return stack;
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
}
