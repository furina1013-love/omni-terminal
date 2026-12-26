package com.omniterm;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * 可选的 Mod Menu 集成：安装了 Mod Menu 时，在模组列表里提供"配置"按钮，
 * 打开游戏内配置界面（不安装 Mod Menu 时本类不会被加载）。
 */
public final class ModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return ConfigScreen::new;
    }
}
