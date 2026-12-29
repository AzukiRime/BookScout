package bookscout;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;

// Loaded only by JEI. Typing a search term must never reroll an offer.
@JeiPlugin
public final class JeiCompat implements IModPlugin {
    @Override public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("bookscout", "focus");
    }
    @Override public void onRuntimeAvailable(IJeiRuntime runtime) {
        BookScout.searchFocused = runtime.getIngredientListOverlay()::hasKeyboardFocus;
    }
    @Override public void onRuntimeUnavailable() {
        BookScout.searchFocused = () -> false;
    }
}
