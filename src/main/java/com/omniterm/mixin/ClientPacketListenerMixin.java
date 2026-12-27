package com.omniterm.mixin;

import com.omniterm.StorageService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 监听容器内容同步与服务端关闭菜单，后台会话只处理菜单不碰终端界面。 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Inject(method = "handleContainerContent", at = @At("TAIL"))
    private void omniterm$onContent(ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
        StorageService.get().onContainerPacket();
        StorageService.get().onContentSynced(packet.containerId());
    }

    @Inject(method = "handleContainerSetSlot", at = @At("TAIL"))
    private void omniterm$onSlot(ClientboundContainerSetSlotPacket packet, CallbackInfo ci) {
        StorageService.get().onContainerPacket();
    }

    @Inject(method = "handleContainerClose", at = @At("HEAD"), cancellable = true)
    private void omniterm$onClose(ClientboundContainerClosePacket packet, CallbackInfo ci) {
        Minecraft minecraft = Minecraft.getInstance();
        if (StorageService.get().onServerClosedMenu(minecraft, packet.getContainerId())) {
            ci.cancel();
        }
    }
}
