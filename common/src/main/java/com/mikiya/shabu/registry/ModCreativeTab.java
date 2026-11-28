package com.mikiya.shabu.registry;

import com.mikiya.shabu.MikiyaShabu;
import dev.architectury.registry.CreativeTabRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

public final class ModCreativeTab {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(MikiyaShabu.MOD_ID, Registries.CREATIVE_MODE_TAB);

    public static final RegistrySupplier<CreativeModeTab> MAIN = TABS.register("main",
            () -> CreativeTabRegistry.create(builder -> builder
                    .title(Component.translatable("itemGroup.mikiya.main"))
                    .icon(() -> new ItemStack(ModItems.RESTAURANT_DEED.get()))
                    .displayItems((params, output) -> ModItems.ITEMS.forEach(item -> output.accept(item.get())))));

    private ModCreativeTab() {
    }
}
