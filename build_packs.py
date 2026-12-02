"""Validate and rebuild the Soul Stone resource pack artifacts.

Run from anywhere:  python build_packs.py
"""
import hashlib
import json
import os
import zipfile

ROOT = os.path.dirname(os.path.abspath(__file__))

PACKS = [
    ("resourcepack", "SoulStone-ResourcePack.zip"),
    ("resourcepack_fast", "SoulStone-ResourcePack-UltraFast.zip"),
    ("merged_resourcepack", "RoopKotha-AllInOne-ResourcePack.zip"),
]


def read_text(path):
    with open(path, "r", encoding="utf-8") as handle:
        return handle.read()


def validate(pack_dir):
    base = os.path.join(ROOT, pack_dir)

    item_def = json.loads(read_text(os.path.join(base, "assets", "minecraft", "items", "nether_star.json")))
    model = item_def["model"]
    assert model["type"] == "minecraft:range_dispatch", f"{pack_dir}: wrong model type"
    assert model["property"] == "minecraft:custom_model_data", f"{pack_dir}: wrong property"
    assert model["fallback"]["model"] == "minecraft:item/nether_star", f"{pack_dir}: fallback is not vanilla"
    assert len(model["entries"]) == 1, f"{pack_dir}: expected one entry"
    entry = model["entries"][0]
    assert float(entry["threshold"]) == 10001.0, f"{pack_dir}: wrong threshold"
    assert entry["model"]["model"] == "minecraft:item/soul_stone", f"{pack_dir}: wrong entry model"
    assert "select" not in json.dumps(item_def), f"{pack_dir}: stale select definition"

    legacy = json.loads(read_text(os.path.join(base, "assets", "minecraft", "models", "item", "nether_star.json")))
    assert legacy["textures"]["layer0"] == "minecraft:item/nether_star", f"{pack_dir}: vanilla layer0 replaced"
    assert legacy["overrides"][0]["predicate"]["custom_model_data"] == 10001, f"{pack_dir}: wrong legacy predicate"

    cit = read_text(os.path.join(base, "assets", "minecraft", "optifine", "cit", "items", "soul_stone.properties"))
    assert "nbt.CustomModelData=10001" in cit, f"{pack_dir}: CIT lacks CustomModelData gate"
    assert "nbt.display.Name=" in cit, f"{pack_dir}: CIT lacks display name gate"

    forbidden = os.path.join(base, "assets", "minecraft", "textures", "item", "nether_star.png")
    assert not os.path.exists(forbidden), f"{pack_dir}: vanilla nether star texture override present"

    print(f"[OK] {pack_dir}")


def build(source_dir, output_name):
    source = os.path.join(ROOT, source_dir)
    output = os.path.join(ROOT, output_name)

    files = []
    for dirpath, _, filenames in os.walk(source):
        for filename in filenames:
            files.append(os.path.join(dirpath, filename))
    files.sort(key=lambda p: os.path.relpath(p, source).replace("\\", "/"))

    with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for path in files:
            archive.write(path, os.path.relpath(path, source).replace("\\", "/"))

    with open(output, "rb") as handle:
        sha1 = hashlib.sha1(handle.read()).hexdigest()
    print(f"[ZIP] {output_name}: {os.path.getsize(output):,} bytes, sha1={sha1}")
    return sha1


def main():
    for source_dir, _ in PACKS:
        validate(source_dir)

    print()
    hashes = {}
    for source_dir, output_name in PACKS:
        hashes[output_name] = build(source_dir, output_name)

    print()
    print("ULTRAFAST_SHA1=" + hashes["SoulStone-ResourcePack-UltraFast.zip"])


if __name__ == "__main__":
    main()
