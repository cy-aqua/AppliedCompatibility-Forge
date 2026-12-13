**English** | [简体中文](README_zh.md)

# AppliedCompatibility (Forge Edition)

> **Fork Notice:** This repository (`cy-aqua/AppliedCompatibility-Forge`) is a **Minecraft 1.12.2 Forge + GameFixerUpper (Java 21)** adaptation fork based on [FormlessDragon/AppliedCompatibility](https://github.com/FormlessDragon/AppliedCompatibility), licensed under **LGPL-3.0** (see [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)).
>
> **Runtime Requirements:** Minecraft 1.12.2 + Forge `14.23.5.2860` + **Java 21** + **MixinBooter** + **GameFixerUpper** + [Applied Energistics 2 Supergiant (Forge Edition)](https://github.com/cy-aqua/Applied-Energistics-2-Supergiant-Forge).
>
> **Note:** The runtime mod ID (`appliedenergistics2`) is intentionally preserved so legacy AE2 / AE2-UEL dependent mods (such as GTCEu and GTLiteCore) resolve cleanly.

## Key Forge Edition Additions & Fixes

- **GTCEu / GTLiteCore ME Pattern Input Hatch & Mirror Bridge:** Supports multi-controller sharing, push-gate and recipe wake stabilization, `SerializableFluidList` / `SerializableItemList` compatibility, MUI2 refund-to-ME & dual 5×4 buffered-materials floating panel, read-only mirror overlay (`0x80404040`) and 9-second master locator highlight, plus pattern terminal naming/upload integration.
- **Large Quantum Storage Array (`MultiblockQuantumChest` / `MultiblockQuantumTank` / `PartMachineQuantumAccessHatch`):** Full AE2 storage integration with 4-state access control (`READ_WRITE` / `READ` / `WRITE` / `NO_ACCESS`), sticky mode toggle, `IPriorityHost` Priority Tuner support, and O(1) incremental sync for 10,000+ item types and `> Long.MAX_VALUE` capacities.
- **Optional Non-Intrusive Addon Guard Modules** (loaded only when the target addon is installed; zero overhead otherwise):
  - `appcompat.circuit-card.mixin.json`: Hardened `ae2gtaddon:circuit_card` integration (probe-safe & rollback-safe circuit configuration, no-circuit `-1` reset, P2P passthrough, `BlockingMode.YES` filtering, client-persisted encoding toggle, and `ExtendedEncodingTermPart` compatibility).
  - `appcompat.ymadditions.mixin.json`: Cross-dimension null/unload guards, sync throttling, `RF/t` → `AE/t` display fix, and Cleanroom-jar bootstrap compatibility for `ymadditions`.

---

# AppliedCompatibility (Upstream Notes)

A plugin for Applied Energistics 2 Supergiant that fixes compatibility for mods used with AE2 and AE2UEL.

# Completed Compatibility

[MMCE](https://www.curseforge.com/minecraft/mc-mods/modularmachinery-community-edition) v2.3.2

[GTCEU](https://www.curseforge.com/minecraft/mc-mods/gregtech-ce-unofficial) v2.8.10-beta

[PackagedAuto](https://www.curseforge.com/minecraft/mc-mods/packagedauto) v1.0.24.73

[EnderIO](https://www.curseforge.com/minecraft/mc-mods/ender-io) 1.12.2-5.3.72

PlusTiC

[Building Gadgets](https://www.curseforge.com/minecraft/mc-mods/building-gadgets)

[Sonar Core](https://www.curseforge.com/minecraft/mc-mods/sonar-core)

[PneumaticCraft](https://www.curseforge.com/minecraft/mc-mods/pneumaticcraft-repressurized) 1.12.2-0.11.15-398