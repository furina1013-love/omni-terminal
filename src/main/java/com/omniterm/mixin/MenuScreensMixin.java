package com.omniterm.mixin;

import com.omniterm.StorageService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 后台会话期间拦截原版界面创建，只建菜单不显示界面。 */
@Mixin(MenuScreens.class)
public abstract class MenuScreensMixin {
    @Inject(method = "create", at = @At("HEAD"), cancellable = true)
    private static <T extends AbstractContainerMenu> void omniterm$claimMenu(MenuType<T> type, Minecraft minecraft,
            int containerId, Component title, CallbackInfo ci) {
        if (StorageService.get().claimMenu(minecraft, type, containerId)) {
            ci.cancel();
        }
    }
}
