package io.github.abasbdjasdl.silverlighting;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.ISubtypeRegistration;
import net.minecraft.resources.ResourceLocation;

@JeiPlugin
public final class SilverLightingJei implements IModPlugin {
    @Override public ResourceLocation getPluginUid() {
        return SilverLighting.id("blades");
    }

    @Override public void registerItemSubtypes(ISubtypeRegistration registration) {
        // Resharped reads the blade key from the capability or the recipe's bladeState tag.
        registration.registerSubtypeInterpreter(SilverLighting.BLADE.get(),
                (stack, context) -> stack.getDescriptionId());
    }
}
