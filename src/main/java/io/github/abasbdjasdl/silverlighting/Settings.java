package io.github.abasbdjasdl.silverlighting;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

final class Settings {
    private static final ForgeConfigSpec.Builder CONFIG = new ForgeConfigSpec.Builder();
    static final ForgeConfigSpec.BooleanValue PVP = CONFIG.define("canAttackPlayer", false);
    static final ForgeConfigSpec.BooleanValue PASSIVE = CONFIG.define("canAttackAllMob", true);
    static final ForgeConfigSpec.BooleanValue ANTI = CONFIG.define("canUseAntiCrystal", true);
    static final ForgeConfigSpec.BooleanValue UNSWERVING = CONFIG.define("isUnswervingEnable", true);
    static final ForgeConfigSpec.BooleanValue VOICES = CONFIG.define("receiveBladeMessages", true);

    private Settings() {}

    static void register() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, CONFIG.build());
    }
}
