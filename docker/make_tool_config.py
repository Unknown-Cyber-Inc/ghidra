#!/usr/bin/env python3
"""Derive a CodeBrowser tool configuration that has the Unknown Cyber plugin enabled and its
window docked on the right, from Ghidra's own default CodeBrowser tool.

    make_tool_config.py <GHIDRA_INSTALL_DIR> <output .tcd>

Ghidra keeps the user's tool chest in <user settings>/tools/<mangled name>.tcd; dropping the
result in there as `_code_browser.tcd` makes every CodeBrowser launch open with the panel already
present (no "Configure plugins" step).  Used by docker/Dockerfile at image build time.
"""
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

PACKAGE = "Unknown Cyber"
EXTENSION = "UnknownCyber"
PROVIDER_NAME = "Unknown Cyber"
PROVIDER_OWNER = "UnknownCyberPlugin"
INSTANCE_ID = "7421990000000000001"
# Share of the window given to the panel.  Ghidra stores DIVIDER_LOCATION in thousandths of the
# split, not pixels (143 in the stock CodeBrowser tool is the 14 % program-tree column).
PANEL_SHARE = 0.30


def main(install_dir: str, output: str) -> None:
    jar = next(Path(install_dir).glob("Ghidra/Configurations/*/lib/*.jar"), None)
    if jar is None:
        sys.exit("no Ghidra/Configurations/*/lib jar under " + install_dir)
    with zipfile.ZipFile(jar) as zf:
        xml = zf.read("defaultTools/CodeBrowser.tool")
    root = ET.fromstring(xml)
    tool = root.find("TOOL")
    if tool is None:
        sys.exit("unexpected tool XML: no <TOOL>")

    # 1. enable the plugin package (every plugin in it; ours is the only one)
    if not any(p.get("NAME") == PACKAGE for p in tool.findall("PACKAGE")):
        packages = tool.findall("PACKAGE")
        index = list(tool).index(packages[-1]) + 1 if packages else 1
        tool.insert(index, ET.Element("PACKAGE", {"NAME": PACKAGE}))

    # 2. record the extension as known to the tool (Ghidra only prompts "New extension plugins
    #    detected" for extensions outside the installation folder, but be explicit anyway)
    extensions = tool.find("EXTENSIONS")
    if extensions is None:
        extensions = ET.SubElement(tool, "EXTENSIONS")
    if not any(e.get("NAME") == EXTENSION for e in extensions.findall("EXTENSION")):
        ET.SubElement(extensions, "EXTENSION", {"NAME": EXTENSION})

    # 3. dock the window on the right of everything else
    root_node = tool.find("ROOT_NODE")
    if root_node is None:
        sys.exit("unexpected tool XML: no <ROOT_NODE>")
    width = int(root_node.get("WIDTH", "1637"))
    height = int(root_node.get("HEIGHT", "931"))
    existing = [child for child in root_node if child.tag in ("SPLIT_NODE", "COMPONENT_NODE")]
    if existing and not _already_docked(root_node):
        old = existing[0]
        position = list(root_node).index(old)
        root_node.remove(old)
        split = ET.Element("SPLIT_NODE", {
            "WIDTH": str(width), "HEIGHT": str(height - 115),
            "DIVIDER_LOCATION": str(round((1 - PANEL_SHARE) * 1000)), "ORIENTATION": "HORIZONTAL",
        })
        split.append(old)
        node = ET.SubElement(split, "COMPONENT_NODE", {"TOP_INFO": "0"})
        ET.SubElement(node, "COMPONENT_INFO", {
            "NAME": PROVIDER_NAME, "OWNER": PROVIDER_OWNER, "TITLE": PROVIDER_NAME,
            "ACTIVE": "true", "GROUP": "Default", "INSTANCE_ID": INSTANCE_ID,
        })
        root_node.insert(position, split)
    ET.indent(root, space="    ")
    Path(output).parent.mkdir(parents=True, exist_ok=True)
    Path(output).write_bytes(b'<?xml version="1.0" encoding="UTF-8"?>\n' + ET.tostring(root, encoding="utf-8"))
    print("wrote", output)


def _already_docked(node) -> bool:
    return any(info.get("OWNER") == PROVIDER_OWNER for info in node.iter("COMPONENT_INFO"))


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
