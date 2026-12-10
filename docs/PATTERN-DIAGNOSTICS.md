# Pattern input runtime diagnostics

This is a diagnostic package, not a fix for the reported stopped large assembler. The owner has confirmed structure formation. Exact saved identities and original neutron-reflector registration replay work offline; the natural session's final map, controller membership and transformed interfaces still need observation.

Diagnostics are OFF by default. Add this JVM argument before one manual restart:

```
-Dappcompat.patternDiagnostics=true
```

The late loader queues appcompat.pattern-diagnostics.mixin.json only with that property. Quantity and stocking-order configs retain their existing loading rules. Removing the property and restarting disables diagnostic hooks. No launcher file is changed by this delivery, and no client is started automatically.

After startup, confirm that the log adds appcompat.pattern-diagnostics.mixin.json without PREPARE/APPLY/VERIFY errors. Reproduce the existing stalled order on the formed large assembler; wait at least30seconds between deliberately different diagnostic attempts. Preserve the full latest.log. JVM arguments are not Minecraft game arguments.

Search for [PatternDiag]. Expected boundaries are:

- push / availability: medium class and coordinates, original push outcome, controller snapshot.
- search-enter / search-gate / input-gate / output-gate: actual return values, formed/distinct flags, logic class, dualAdapter interface, final map name, progress, existing update flags and controller parts.
- should-update / dual-enumeration: the original method's return or iterator-return observation. The diagnostic never calls shouldUpdate itself or advances the iterator.
- map-result: the actual production findRecipe return, map name, voltage, input-entry counts, recipe EU/t and duration. The diagnostic performs no additional lookup.
- controller-check / power / item-output / fluid-output / simulated-input-match / consuming-input-match / subtick-capacity / prepare / setup-started: actual original return values. observedFalseStages is the set of false results observed in that search context, including earlier candidates; it does not mean every listed stage is the cause of the currently successful candidate.

The controller snapshot reads the actual parts list and raw PatternSlot item/fluid lists, including identities, quantities and bounded NBT summaries. It never invokes inventory cleanup, extraction, matching, update consumption or part attachment for observation. Mirror snapshots read the existing master reference without relinking it. Failed observations are contained. The log is informational and does not change method returns, cancellation, holder clearing or consumption order.

Logging is limited per event/object to one sample per30seconds; unchanged states are not logged again. Full snapshots are skipped during the cooldown. A first order can produce several distinct boundary lines; there is no per-tick log stream. Inventory and update flags are verified unchanged by100 repeated observations on real GTLite slot objects. The rate cache is bounded. Diagnostics have observational CPU/logging cost when enabled and should be disabled after collecting evidence.

Optional JVM arguments for a separate manual export run:

```
-Dmixin.debug.export=true
-Dmixin.debug.verbose=true
```

These may create a large .mixin.out directory in the instance working directory. They are optional; the standard diagnostic run needs only appcompat.patternDiagnostics. Preserve exported MultiblockRecipeLogic, AbstractRecipeLogic, RecipeMap, Recipe and the GTLite pattern hatch/mirror classes if available. A focused offline transform is not evidence of natural-session APPLY.

Interpret observations conservatively. dualAdapter=false identifies missing natural interface application. A missing pattern part in the controller list identifies a membership boundary. found=false identifies the actual map lookup boundary and requires comparing exact identities and runtime recipe mutations. A false power/output/input-match result identifies an observed rejection. prepare=true and setup-started=true with deducted input move the investigation to progress/output return. Absence of a log is not itself a proven failure: first check the JVM property, late queue, order presence and whether the relevant method ran.

Do not remove or reinsert a pattern holding unconsumed materials merely to collect diagnostics without considering the part's refund behavior. Reproduce the same request normally and retain save backups through the owner's normal process. This delivery does not write saves.
