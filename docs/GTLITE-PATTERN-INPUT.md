# GTLite pattern input parts: operation and diagnostic boundaries

This explanation is based on javap -p -c -s of the deployed gregtech-1.12.2-master-#2901.jar and gtlitecore-1.0.0.jar, plus the production compatibility bridge. Evidence is under evidence/stage5-stocking-pattern. It does not claim whole-machine success or actual Mixin APPLY validation. This readable English version replaces text damaged into literal question marks; the correction changes documentation only.

## Bus, buffer and mirror

The ME Crafting Pattern Input Bus (5070, tier 5) accepts item orders. The ME Crafting Pattern Input Buffer (5071, tier 6) supports items and fluids. Both use PartMachineMECraftingPatternInputHatch, with a different supportFluids flag. Each of 36 pattern slots has a separate PatternSlot material inventory. Nine manual slots and a ghost circuit provide shared inputs. Order materials are not simply inserted into an ordinary GT import bus.

The mirror (5072) binds to a master using a data stick, shares its inventory and forwards update notifications. It is not an independent pattern provider or a second copy of materials. Master removal, invalid links, chunk loading and mirror-controller notification are diagnostic points. Seeing materials through both master and mirror does not mean there are two inventories.

## From AE request to stored order materials

The EncodedPatternItem compatibility interface delegates to LegacyPatternDetails. It accepts processing patterns, preserves item/fluid identity, NBT and quantity, and rejects unsupported resources or amounts beyond the legacy int range. A GTLite PatternSlot caches the legacy details; provideCrafting advertises valid details and their medium. GtceuManagedNodeHost registers a new ICraftingProvider service before node creation. LegacyCraftingProvider retains original details/medium pairs and resolves equal native patterns after refresh.

A successful AE plan only establishes that a provider advertised the pattern. On push, LegacyCraftingProvider converts KeyCounter entries to InventoryCrafting: actual ItemStacks for items and GenericStack wrappers for fluids. FakeFluids/FakeItemRegister recognize and decode fluid wrappers. The bridge rejects multiplier != 1. It preserves holders when the medium is busy or refuses the push, and clears them once after acceptance.

Actual GTLite pushPattern checks an active proxy and workingEnabled. The item-only bus rejects fluid packets. It then finds an internal PatternSlot whose details compare equal and calls insertItemsAndFluids, which copies or merges materials into that slot's itemInventory/fluidInventory. It calls onOrderInputsChanged(false), setting justHadNewItems, notifying the controller through importItems and notifying mirrors. Original isBusy always returns false; this does not prove the inventory is empty or the machine has started. The original push path has no direct markDirty call. Persistence and notification behavior require full runtime validation; that absence alone is not an established cause of the owner's stopped-machine symptom.

## How a multiblock finds and consumes the materials

The part registers IMPORT_ITEMS, but its ordinary importItems is a zero-slot GTItemStackHandler in the actual jar. A machine that only enumerates ordinary import capabilities will not automatically see PatternSlot materials. GTLite MixinMultiblockRecipeLogic must actually apply to the MultiblockRecipeLogic used by the controller, and getMultiblockParts must include the master or linked mirror.

The dual-input path enumerates PatternedSingletonDualInputProxy.inventories, skips empty slots and finds/caches candidates using getPatternInputs (pattern inputs plus shared materials). It then gets each real slot's getConsumableItemHandler/getConsumableFluidHandler. The item handler combines the dynamic material list, ghost circuit and manual slots. DynamicFluidTank directly references the fluid list. Successful setupAndConsumeRecipeInputs precedes setupRecipe; GT then handles operation and output. A candidate match does not guarantee consumption: voltage, maintenance, output capacity, special machine conditions and actual materials must also satisfy the machine.

Finished output must leave the machine through output buses/hatches and a connected AE return path. The pattern input buffer does not generate output itself. refund handles unused input materials using poweredInsert into AE and retains leftovers that cannot be inserted. Removal may drop items or fluid packets. Refunding unused inputs is separate from collecting completed output.

## Required conditions and observations

1. Encode a processing recipe supported by this exact machine, with correct identities, NBT, quantities, fluids and shared circuit. An item-only bus cannot accept fluid orders.
2. Verify network power/channels, active node and enabled part. Verify the structure is actually formed and accepts this part. No formed-structure evidence was supplied for the reported failure; formation cannot be assumed.
3. After the terminal advertises the pattern, observe whether pushPattern is called, its return value and holder clearing. A refused push must retain materials. An accepted push should increase the matching PatternSlot inventory exactly once.
4. Check whether this controller's recipe logic implements SingletonDualInputAdapter and whether the GTLite Mixin actually applied. A log entry adding its configuration is insufficient. Check dual-input enumeration, nonempty inventory visibility and shouldUpdate/notifications.
5. Observe candidate selection and actual consumable-handler contents, then setupAndConsumeRecipeInputs, inventory deduction, progress and output. Failure must not repeatedly consume materials or cause duplicate pushes.
6. For mirrors, verify the master link and shared backing inventory. Check conservation across repeated requests/consumption, disconnection, disablement, blocking, pattern replacement, chunk reload and save/reload.

## What was and was not verified offline

Actual PatternSlot.insertItemsAndFluids, getItemInputs/getFluidInputs and DynamicFluidTank simulated/actual drain were executed offline. Stored items/fluids are visible, actual drain changes the fluid list, and shrinking returned item references can empty the real slot. This test bypasses world/controller construction. It does not establish the complete real pushPattern, recipe search, setupAndConsumeRecipeInputs, output or mirror chain.

The inspected latest.log covers 2026-12-10 16:27:09 to 17:04:16. Line 1028 records adding mixins.gtlitecore.gregtech.json, without proof of dual-input Mixin APPLY. The concrete machine, recipe and structure evidence are missing, and the log is not confirmed to correspond to the failed request. The stopped-machine root cause remains unconfirmed. No speculative production fix was added for it.

## Follow-up integration evidence

The later evidence/stage5-pattern-chain investigation independently applied the actual GTLite MixinMultiblockRecipeLogic using MixinBooter 10.7's Mixin engine and MixinExtras, then executed the transformed class. Item and fluid cases run the production LegacyCraftingProvider, actual hatch.pushPattern and PatternSlot, actual dynamic handlers, RecipeMap.compileRecipe/findRecipe, the transformed dual-input search, and GT setupAndConsumeRecipeInputs/setupRecipe. Disabled pushes preserve holders; blocked output and insufficient power do not consume; success consumes once and a second consume fails. The fixture uses an actual GT Vacuum Freezer controller object, deterministic test recipe data and injected world/network/energy boundary state, without a running game or registry lifecycle. It does not certify physical formation, every machine-specific condition or the owner's exact live machine.

Read-only parsing of the existing save found a large assembler near (-495,5,-570) and a pattern input buffer at (-499,4,-570). The buffer persisted ten sets of the neutron reflector ingredients and 46080 mB tin alloy. This establishes persisted order inventory for that saved state, not structure formation or successful execution. The exact large assembler's recipe logic inherits the common transformed search; its static block registry is not initialized in the isolated fixture. See the follow-up report for detailed limits and engine harness diagnostics. No general compatibility defect was established by these passing representative paths, so no speculative production patch or redeployment was made in the follow-up.
