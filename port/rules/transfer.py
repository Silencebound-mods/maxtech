"""Rules of work package `transfer`: the transfer bridge: the vendored api (port/shim/.../shim/transfer/**) and Lib code on it (port/errors.md, "Ownership").

Only this package edits this module. Scope each rule with files= to the files the package owns (port/ownership.txt);
convert.py warns when a rule here changes a file another package owns.
"""

from framework import ImportMove, Regex, Rename, Transform  # noqa: F401

_FE_LOOKUPS = ("lib/common/src/main/java/dev/silencebound/maxtech/lib/energy/FeLookups.java",)

RULES = [
    # 1.21.1's neoforge namespace has no energy_handler capability; the vendored one (shim bridge.Capabilities) is
    # maxtech_lib:energy_handler, and FeLookups gets it by name (create-or-get).
    Regex(r'"neoforge", "energy_handler"', '"maxtech_lib", "energy_handler"', scope="all", files=_FE_LOOKUPS),
    Regex(r"\{@code neoforge:energy_handler\}", "{@code maxtech_lib:energy_handler}", scope="all",
          files=_FE_LOOKUPS),
]

_BRIDGE = ("lib/neoforge/src/main/java/dev/silencebound/maxtech/lib/neoforge/transfer/ResourceHandlerBridge.java",)

RULES += [
    # 1.21.1 handlers behind the Legacy* wrappers have no transactions: they reach Lib's ports as non-transactional
    # KindHandlers, so KindMoves moves through them foreign side last instead of trusting the deferred ledger.
    Regex(r"Optional\.of\(new Wrapped\(current\)\)",
          "Optional.of(dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy.ForeignKinds.wrap(current, "
          "new Wrapped(current), toResource))", files=_BRIDGE),
    Regex(r"which\n \* always take part in transactions\.",
          "which\n * take part in transactions, except 1.21.1 handlers ({@code ForeignKinds}).", scope="all",
          files=_BRIDGE),
]

_ITEM_SIDE = ("lib/common/src/main/java/dev/silencebound/maxtech/lib/transfer/ItemHandlerSide.java",)

# Main's ItemChannel moves a handler that cannot roll back through KindMoves foreign side last (#123); the handler
# answers that in ItemHandlerSide, which is always transactional on 26.1. A 1.21.1 handler behind a LegacyDirect
# wrapper is not: its moves happen at once and skip the deferred ledger, as ForeignKinds' (owner, 2026-11-28).
_LEGACY_PKG = "dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy"
_LEGACY = f"{_LEGACY_PKG}.LegacyDirect"
_SIDE_EDITS = [
    ("""    @Override
    public long insert(ItemResource resource, long amount, TransactionContext transaction) {
        ResourceHandler<ItemResource> current = handler;
""",
     f"""    /** 1.21.1: {{@code handler}} as direct moves when it is a 1.21.1 handler without transactions, else null. */
    private {_LEGACY_PKG}.@Nullable LegacyDirect<ItemResource> direct() {{
        return {_LEGACY}.of(handler);
    }}

    @Override
    public long insert(ItemResource resource, long amount, TransactionContext transaction) {{
        {_LEGACY}<ItemResource> direct = direct();
        if (direct != null) {{
            return amount <= 0 ? 0 : direct.insertNow(resource, (int) Math.min(Integer.MAX_VALUE, amount));
        }}
        ResourceHandler<ItemResource> current = handler;
"""),
    ("""    @Override
    public long extract(ItemResource resource, long amount, TransactionContext transaction) {
        ResourceHandler<ItemResource> current = handler;
""",
     f"""    @Override
    public long extract(ItemResource resource, long amount, TransactionContext transaction) {{
        {_LEGACY}<ItemResource> direct = direct();
        if (direct != null) {{
            return amount <= 0 ? 0 : direct.extractNow(resource, (int) Math.min(Integer.MAX_VALUE, amount));
        }}
        ResourceHandler<ItemResource> current = handler;
"""),
    ("""    public boolean transactional() {
        return true;
    }
""",
     """    public boolean transactional() {
        return direct() == null;
    }
"""),
    ("""    public long simulateInsert(ItemResource resource, long amount, TransactionContext transaction) {
        try (Transaction nested""",
     f"""    public long simulateInsert(ItemResource resource, long amount, TransactionContext transaction) {{
        {_LEGACY}<ItemResource> direct = direct();
        if (direct != null) {{
            return amount <= 0 ? 0 : direct.simulateInsertNow(resource, (int) Math.min(Integer.MAX_VALUE, amount));
        }}
        try (Transaction nested"""),
    ("""    public long simulateExtract(ItemResource resource, long amount, TransactionContext transaction) {
        try (Transaction nested""",
     f"""    public long simulateExtract(ItemResource resource, long amount, TransactionContext transaction) {{
        {_LEGACY}<ItemResource> direct = direct();
        if (direct != null) {{
            return amount <= 0 ? 0 : direct.simulateExtractNow(resource, (int) Math.min(Integer.MAX_VALUE, amount));
        }}
        try (Transaction nested"""),
]


def _item_side(text: str, rel: str) -> str:
    for old, new in _SIDE_EDITS:
        if text.count(old) != 1:
            raise SystemExit(f"transfer.py: ItemHandlerSide changed on main; re-check the foreign-last edit at:\n{old}")
        text = text.replace(old, new)
    return text


RULES += [
    Transform(_item_side, name="ItemHandlerSide: 1.21.1 handlers move at once", files=_ITEM_SIDE),
]
