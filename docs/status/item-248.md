# Item 248 — ~~Nothing says that a project's copy of the repository is behind~~ — CLOSED 2027-01-02: Eclipse says it, and updates it

Its entry in the index is [item 248](../current-status.md#item-248).

> **CLOSED 2027-01-02.** A copy that is behind is said to be, once a day, and is updated by a press of a button or by *Pull*
> in the Git plugin's view.
>
> **Guard:** in jop-eclipse `UpdatesTest` and `JopCopyTest`, on repositories made there.

---

**Opened 2026-12-31** (owner: "integrate or reuse the git plugin to indicate the jop repo needs a pull"). The wizard clones
`jop-spinalhdl` into a project; what comes later is not there, and nobody says so.

- **Eclipse's Git plugin alone is not enough:** it counts commits behind only after a fetch, and does not know a folder
  that Eclipse is told not to look through.
- **Meant:** the plugin fetches in the background when Eclipse starts, at most once a day, which a preference turns off;
  a project that is behind says by how many commits, with a button to update it. `git pull --ff-only`: a copy
  with changes in the way is left as it is, and that is said. The next build makes what is new.
- **Made 2027-01-01,** in the plugin (`JopCopy`, `Updates`; `JopCopyTest` and `UpdatesTest`, on repositories made there): a popup
  with *Update it*, *Update jop-spinalhdl* in the project's menu, a page *Repository* in its properties, and the preference with its *Default*. Only
  for a project's own copy: the one in the preferences is for its owner to look after.
- **Made 2027-01-02** (owner: "i feel it should show up"): the copy is in the Git plugin's view, *Git Repositories* (`GitView`), from the wizard on,
  or from Eclipse's next start for a project that was there before. The test pulls a commit from that view. It is put there once: whoever takes it out is not
  given it again. The plugin does not need the Git plugin.
