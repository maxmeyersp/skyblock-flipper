#!/usr/bin/env python3
"""Builds skyblock-flipper.mrpack: a Modrinth modpack (Fabric) containing this mod plus Fabric API.
Lunar Client, Modrinth App and Prism can import it directly.

Usage: make_mrpack.py <mod.jar> <version> <out.mrpack>
"""
import json
import sys
import zipfile

MINECRAFT = "26.2"
FABRIC_LOADER = "0.20.1"
# Fabric API 0.161.2+26.2 from Modrinth (hashes from api.modrinth.com).
FABRIC_API = {
    "path": "mods/fabric-api-0.161.2+26.2.jar",
    "hashes": {
        "sha1": "8f9e9b7263127296ff1c607b3944138599ce9919",
        "sha512": "65591eb493e3061a1b1a626ccd97af6f40cf7d5884eea1a7ec98200b026028090ab9b922ad1f4287a1e4ada213979f928467dc474ad70e655c1a48ef462f8271",
    },
    "env": {"client": "required", "server": "unsupported"},
    "downloads": ["https://cdn.modrinth.com/data/P7dR8mSH/versions/DObWGuFb/fabric-api-0.161.2%2B26.2.jar"],
    "fileSize": 2574552,
}

jar, version, out = sys.argv[1:4]
index = {
    "formatVersion": 1,
    "game": "minecraft",
    "versionId": version,
    "name": "SkyBlock Flipper",
    "summary": "SkyBlock Flipper mod for Hypixel SkyBlock on Fabric " + MINECRAFT,
    "files": [FABRIC_API],
    "dependencies": {"minecraft": MINECRAFT, "fabric-loader": FABRIC_LOADER},
}
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    z.writestr("modrinth.index.json", json.dumps(index, indent=2))
    z.write(jar, "overrides/mods/" + jar.replace("\\", "/").split("/")[-1])
print("wrote", out)
