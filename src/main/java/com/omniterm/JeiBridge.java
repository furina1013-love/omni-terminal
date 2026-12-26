package com.omniterm;

import com.mojang.blaze3d.platform.InputConstants;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.item.ItemStack;

/**
 * 可选的 JEI 桥接：仅在 JEI 已加载时才会被加载（由 OmniTerminal.jeiLoaded 保护）。
 * 在终端里悬停物品按 JEI 的"配方/用途"键时，直接打开 JEI 配方界面。
 */
final class JeiBridge {
    private static IJeiRuntime runtime;

    private JeiBridge() {}

    static void setRuntime(IJeiRuntime r) {
        runtime = r;
    }

    static boolean handleKey(Minecraft mc, KeyEvent event, double mouseX, double mouseY) {
        IJeiRuntime rt = runtime;
        if (rt == null || mc.screen == null) return false;
        InputConstants.Key key = InputConstants.getKey(event);
        RecipeIngredientRole role = null;
        if (rt.getKeyMappings().getShowRecipe().isActiveAndMatches(key)) {
            role = RecipeIngredientRole.OUTPUT;
        } else if (rt.getKeyMappings().getShowUses().isActiveAndMatches(key)) {
            role = RecipeIngredientRole.INPUT;
        }
        if (role == null) return false;
        if (!(mc.screen instanceof TerminalScreen screen)) return false;
        ItemStack stack = screen.jeiIngredientAt(mouseX, mouseY);
        if (stack.isEmpty()) return false;
        IFocus<ItemStack> focus = rt.getJeiHelpers().getFocusFactory()
                .createFocus(role, VanillaTypes.ITEM_STACK, stack);
        rt.getRecipesGui().show(focus);
        return true;
    }
}
