package appeng.api.config;

/**
 * Legacy point-to-point tunnel kinds. The Supergiant API no longer carries this enum, but mods
 * compiled against the classic API (GroovyScript's AE2 integration among them) read it by name,
 * so it is kept here as part of the compatibility surface.
 */
public enum TunnelType {
    ME,
    LIGHT,
    ITEM,
    FLUID,
    REDSTONE,
    RF_POWER,
    FE_POWER,
    IC2_POWER,
    GTEU_POWER
}
