"""Storage on 1.21.1 without its compat (owner 2026-11-28): port/exclude.txt leaves compat/** out, these rules drop
what Storage's other files call of it. Main loads every bridge behind ModList.isLoaded (or, for RS, a check inside
RefinedStorageCompat.init), so without the classes the 1.21.1 build behaves as main does with none of the mods
installed. Each edit is exact; convert stops when main's text changes.
"""

from framework import Transform

_NEO = "storage/neoforge/src/main/java/dev/silencebound/maxtech/storage/neoforge/"


def exact(rel: str, *pairs: tuple[str, str]) -> Transform:
    """Replaces each `old` (which must occur exactly once) with `new` in one file."""

    def run(text: str, path: str) -> str:
        for old, new in pairs:
            if text.count(old) != 1:
                raise SystemExit(f"storage_compat.py: {rel} changed on main; re-check the 1.21.1 edit at:\n{old}")
            text = text.replace(old, new)
        return text

    return Transform(run, name=f"compat out of {rel.rsplit('/', 1)[-1]}", files=(_NEO + rel,))


def _imports(*classes: str) -> tuple[str, str]:
    return ("".join(f"import dev.silencebound.maxtech.storage.neoforge.compat.{c};\n" for c in classes), "")


RULES = [
    exact("MaxtechStorageNeoForge.java",
          _imports("ae2.Ae2Compat", "ae2.Ae2Lang", "curios.CuriosCarriedSource", "curios.CuriosSlots",
                   "ftbteams.FtbTeamsSource", "refinedstorage.RefinedStorageCompat"),
          ("import net.neoforged.fml.ModList;\n", ""),
          ("""        if (ModList.get().isLoaded(FtbTeamsSource.MOD_ID)) {
            FtbTeamsSource.init();
        }
        if (ModList.get().isLoaded(CuriosSlots.MOD_ID)) {
            CuriosCarriedSource.install();
        }
        if (ModList.get().isLoaded(Ae2Lang.MOD_ID)) {
            Ae2Compat.install();
        }
        RefinedStorageCompat.init();
""", "")),
    # the bridges showcase needs AE2 and RS, so the screenshot run always skips it
    exact("dev/ShootClient.java", _imports("ae2.Ae2Lang", "refinedstorage.RefinedStorageCompat"),
          ("boolean bridges = ModList.get().isLoaded(Ae2Lang.MOD_ID) && ModList.get().isLoaded(RefinedStorageCompat.MOD_ID);",
           "boolean bridges = false;")),
    # no recipe viewer and no AE2 bridge, so none of their lines
    exact("datagen/StorageLanguageProvider.java", _imports("ae2.Ae2Lang", "viewer.StorageRecipeViews"),
          ("""        // Recipe viewer pages; StorageRecipeViews holds no JEI classes, so datagen runs without JEI.
        for (StorageRecipeViews.Category category : StorageRecipeViews.categories()) {
            add(category.titleKey(), StorageRecipeViews.englishTitle(category.kind()));
        }
        add(StorageRecipeViews.FE_PER_TICK_KEY, "%s MU/t");
        add(StorageRecipeViews.TOTAL_FE_KEY, "Total: %s MU");
        add(StorageRecipeViews.RESEARCH_KEY, "Needs research: %s");
""", ""),
          ("""        // The network bridge's AE2 side; Ae2Lang holds no AE2 classes.
        Ae2Lang.translations().forEach(this::add);
""", "")),
    exact("datagen/StorageDataGenerators.java",
          ("""        event.createProvider(CuriosSlotDatagen.Entities::new);
        event.createProvider(CuriosSlotDatagen.Tags::new);
""", "")),
]
