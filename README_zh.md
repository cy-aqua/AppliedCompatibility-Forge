[English](README.md) | **简体中文**

# AppliedCompatibility (Forge 版)

> **分支说明：** 本仓库（`cy-aqua/AppliedCompatibility-Forge`）是基于 [FormlessDragon/AppliedCompatibility](https://github.com/FormlessDragon/AppliedCompatibility) 的 **Minecraft 1.12.2 Forge + GameFixerUpper (Java 21)** 适配分支，遵循 **LGPL-3.0** 协议开源（详见 [LICENSE](LICENSE) 与 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)）。
>
> **运行前置：** Minecraft 1.12.2 + Forge `14.23.5.2860` + **Java 21** + **MixinBooter** + **GameFixerUpper** + [Applied Energistics 2 Supergiant (Forge 版)](https://github.com/cy-aqua/Applied-Energistics-2-Supergiant-Forge)。
>
> **注意：** 运行时模组 ID（`appliedenergistics2`）已刻意保留，以便依赖旧版 AE2 / AE2-UEL API 的模组（如 GTCEu 与 GTLiteCore）正常解析。

## Forge 版主要新增与修复

- **GTCEu / GTLiteCore ME 样板输入仓与镜像仓桥接：** 支持多控制器共用保护、推料门控与配方唤醒防抖、`SerializableFluidList` / `SerializableItemList` 兼容、MUI2「一键退回至 ME 网络」与双 5×4 滞留材料浮窗、镜像只读遮罩（`0x80404040`）与 9 秒穿透红框定位，以及样板编码终端改名与上传集成。
- **大型量子存储阵列（`MultiblockQuantumChest` / `MultiblockQuantumTank` / `PartMachineQuantumAccessHatch`）：** 完整接入 AE2 存储系统，支持 4 态读写权限（`READ_WRITE` / `READ` / `WRITE` / `NO_ACCESS`）、粘性模式开关、`IPriorityHost` 优先级调谐器支持，以及针对 10,000+ 品种和超 `Long.MAX_VALUE` 容量的 O(1) 增量同步。
- **可选无侵入附属守卫模块**（仅在检测到对应附属模组时加载，未安装时零开销）：
  - `appcompat.circuit-card.mixin.json`：加固 `ae2gtaddon:circuit_card` 集成（探测零副作用与投料失败回滚、无电路重置为 `NO_CONFIG(-1)`、P2P 透传、`BlockingMode.YES` 过滤、客户端持久化编码开关、`ExtendedEncodingTermPart` 兼容，以及 `PendingSend / sendStacksOut` 补推严格先设电路再进料守卫）。
  - `appcompat.ymadditions.mixin.json`：为 `ymadditions` 补充跨维空指针/卸载守卫、高频同步节流、`RF/t` → `AE/t` 单位显示修正，以及 Cleanroom jar 在 Forge 下的引导兼容。

---

# AppliedCompatibility（上游说明）

用于 Applied Energistics 2 Supergiant 的兼容插件，修复原本面向 AE2 与 AE2-UEL 的模组在 Supergiant 下的兼容性问题。

## 已完成兼容列表

[MMCE](https://www.curseforge.com/minecraft/mc-mods/modularmachinery-community-edition) v2.3.2

[GTCEU](https://www.curseforge.com/minecraft/mc-mods/gregtech-ce-unofficial) v2.8.10-beta

[PackagedAuto](https://www.curseforge.com/minecraft/mc-mods/packagedauto) v1.0.24.73

[EnderIO](https://www.curseforge.com/minecraft/mc-mods/ender-io) 1.12.2-5.3.72

PlusTiC

[Building Gadgets](https://www.curseforge.com/minecraft/mc-mods/building-gadgets)

[Sonar Core](https://www.curseforge.com/minecraft/mc-mods/sonar-core)

[PneumaticCraft](https://www.curseforge.com/minecraft/mc-mods/pneumaticcraft-repressurized) 1.12.2-0.11.15-398
