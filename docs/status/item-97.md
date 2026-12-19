# Item 97 — ~~`JopSmpBramSim` fails its own GC check~~ — FIXED 2026-08-30

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 97](../current-status.md#item-97).


README step 8. Runs the full 100,000,000 cycles in 22m50s, both cores boot and
print "Hello World!", and then the simulation's own assertion fails:

```
FAIL: Did not see 'GC test start'
```

So the cores are alive and the SMP path works; whatever should trigger the GC
phase of this test does not. Not investigated further.
