package github.formlessdragon.appcompat;

import net.minecraftforge.fml.common.Mod;

/**
 * Registers the classic mod id so mods that gate their AE integration on
 * {@code Loader.isModLoaded("appliedenergistics2")} take that path.
 * <p>
 * GregTech CE Unofficial is the important one: its {@code Mods.AppliedEnergistics2} entry is keyed on
 * the legacy id, so with Supergiant running as {@code ae2} every ME bus, hatch and stocking bus stayed
 * switched off and could never join an AE network. The class itself carries no content - all the
 * legacy API surface it needs is provided by this mod's {@code appeng.*} compatibility layer.
 */
@Mod(modid = LegacyAeModIdShim.MOD_ID, name = "Applied Energistics 2 (Supergiant bridge)",
    version = "rv6-stable-7", acceptedMinecraftVersions = "[1.12.2]",
    dependencies = "required-after:ae2", acceptableRemoteVersions = "*")
public final class LegacyAeModIdShim {

    public static final String MOD_ID = "appliedenergistics2";

    public LegacyAeModIdShim() {
    }
}
