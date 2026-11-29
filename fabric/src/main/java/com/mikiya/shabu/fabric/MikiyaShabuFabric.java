package com.mikiya.shabu.fabric;

import com.mikiya.shabu.MikiyaShabu;
import net.fabricmc.api.ModInitializer;

public class MikiyaShabuFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        MikiyaShabu.init();
    }
}
