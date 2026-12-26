package com.omniterm;

import java.util.Optional;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.gui.handlers.IGuiProperties;
import mezz.jei.api.gui.handlers.IScreenHandler;
import mezz.jei.api.runtime.IClickableIngredient;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * 可选的 JEI 集成（仅编译期依赖；未安装 JEI 时本类不会被加载）。
 * 把终端界面注册为 JEI 可识别的界面：鼠标悬停在终端物品/合成结果/背包物品上时，
 * 可按 JEI 的 R（配方）/ U（用途）查看配方，并显示 JEI 的物品列表。
 */
public final class JeiPlugin implements IModPlugin {
    @Override
    public Identifier getPluginUid() {
        return Identifier.fromNamespaceAndPath(OmniTerminal.MOD_ID, "jei");
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiScreenHandler(TerminalScreen.class, new IScreenHandler<TerminalScreen>() {
            @Override
            public IGuiProperties apply(TerminalScreen screen) {
                return new GuiProperties(screen);
            }

            @Override
            public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(
                    IClickableIngredientFactory factory, TerminalScreen screen, double mouseX, double mouseY) {
                ItemStack stack = screen.jeiIngredientAt(mouseX, mouseY);
                if (stack.isEmpty()) return Optional.empty();
                int[] area = screen.jeiAreaAt(mouseX, mouseY);
                return factory.createBuilder(stack).buildWithArea(area[0], area[1], area[2], area[3]);
            }
        });
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        JeiBridge.setRuntime(jeiRuntime);
    }

    @Override
    public void onRuntimeUnavailable() {
        JeiBridge.setRuntime(null);
    }

    private static final class GuiProperties implements IGuiProperties {
        private final TerminalScreen screen;

        GuiProperties(TerminalScreen screen) {
            this.screen = screen;
        }

        @Override public Class<? extends Screen> screenClass() { return TerminalScreen.class; }
        @Override public int guiLeft() { return screen.panelLeft(); }
        @Override public int guiTop() { return screen.panelTop(); }
        @Override public int guiXSize() { return screen.panelWidth(); }
        @Override public int guiYSize() { return screen.panelHeight(); }
        @Override public int screenWidth() { return screen.width; }
        @Override public int screenHeight() { return screen.height; }
    }
}
