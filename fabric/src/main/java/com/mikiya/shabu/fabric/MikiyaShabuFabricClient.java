package com.mikiya.shabu.fabric;

import com.mikiya.shabu.MikiyaShabuClient;
import net.fabricmc.api.ClientModInitializer;

public class MikiyaShabuFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        MikiyaShabuClient.init();
    }
}
