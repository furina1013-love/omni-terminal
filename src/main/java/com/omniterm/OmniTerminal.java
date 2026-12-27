package com.omniterm;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 客户端入口：注册打开终端的按键（默认 G），每 tick 驱动 {@link StorageService} 的状态机。
 */
public final class OmniTerminal implements ClientModInitializer {
    public static final String MOD_ID = "omni-terminal";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static KeyMapping openTerminalKey;
    /** 是否安装了 JEI（只有为 true 时才会加载 JeiBridge / JeiPlugin 相关类）。 */
    public static boolean jeiLoaded;

    @Override
    public void onInitializeClient() {
        openTerminalKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.omni-terminal.open",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_G,
                KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "general"))
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openTerminalKey.consumeClick()) {
                if (client.player != null && client.level != null && client.screen == null) {
                    OmniConfig.load();
                    StorageService.get().startScan(client);
                    client.setScreen(new TerminalScreen());
                }
            }
            StorageService.get().tick(client);
        });
        jeiLoaded = FabricLoader.getInstance().isModLoaded("jei");
        ZoneOverlay.register();
        OmniConfig.load();
        LOGGER.info("Omni Terminal client initialized");
    }
}
