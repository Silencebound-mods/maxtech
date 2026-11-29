"""Storage's client glue on 1.21.1 (port/storage-errors.md, step 3a): the key mapping registration and the reload
listeners of neoforge/client. Its models, renderers and world overlays stay left out until the rendering step
(exclude.txt). Each rule is checked against NeoForge 21.1.268's sources.
"""

import re

from framework import ImportMove, Regex

C = "storage/neoforge/src/main/java/dev/silencebound/maxtech/storage/neoforge/client/"

RULES = [
    # 1.21.1 has no key categories to register: a category is a translation key, sorted after vanilla's by its text
    # (KeyMapping.compareTo); rules/storage_gui.py makes CATEGORY that key.
    Regex(r"^\s*event\.registerCategory\(\w+\.CATEGORY\);\n", "", flags=re.MULTILINE,
          files=(C + "TerminalKeyRegistration.java", C + "CarriedKeyRegistration.java")),
    # 26.1's AddClientReloadListenersEvent is 1.21.1's RegisterClientReloadListenersEvent, without listener ids.
    ImportMove("net.neoforged.neoforge.client.event.AddClientReloadListenersEvent",
               "net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent",
               files=(C + "TerminalTooltipReload.java",)),
    Regex(r"\bAddClientReloadListenersEvent\b", "RegisterClientReloadListenersEvent",
          files=(C + "TerminalTooltipReload.java",)),
    Regex(r"event\.addListener\(MaxtechStorage\.id\(\"\w+\"\),\s*", "event.registerReloadListener(", scope="all",
          files=(C + "TerminalTooltipReload.java",)),
]
