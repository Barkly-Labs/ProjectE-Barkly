#!/usr/bin/env python3
"""Build a review-only item catalog from mod JAR resources; never writes a whitelist."""

import argparse
import json
import re
import tomllib
import zipfile
from collections import defaultdict
from pathlib import Path

ID_RE = re.compile(r"^[a-z0-9_.-]+:[a-z0-9/._-]+$")
CATEGORY_RULES = [
    ("rocket_materials", r"rocket|engine|thruster|nose_cone|space_suit|space_station"),
    ("planetary_materials", r"moon|mars|venus|mercury|glacio|desh|ostrum|calorite|cheese"),
    ("ores", r"ore|raw_"), ("ingots", r"ingot"), ("nuggets", r"nugget"),
    ("dusts", r"dust|powder"), ("plates", r"plate"), ("alloys", r"alloy|steel|refined_obsidian|bronze|electrum"),
    ("gems", r"gem|diamond|emerald|ruby|sapphire|amethyst"), ("crystals", r"crystal"),
    ("machine_parts", r"circuit|control|processor|component|upgrade|gear|coil|wire|cable"),
    ("machinery", r"machine|generator|crusher|enrich|smelter|press|tank|pipe|conveyor"),
    ("tools_equipment", r"tool|sword|pickaxe|axe|shovel|armor|helmet|chestplate|leggings|boots"),
    ("processed_resources", r"purified|ingot|sheet|pellet|substrate|cell|infused|alloy"),
]
PROGRESSION_RE = re.compile(r"rocket|engine|thruster|circuit|processor|alloy|machine|moon|mars|venus|glacio|desh|ostrum|calorite|enriched|polonium|antimatter|uranium|refined_obsidian|advanced|elite|ultimate|atomic|fusion|fission|creative", re.I)


def classify(path: str) -> tuple[str, bool]:
    name = path.rsplit(":", 1)[-1]
    for category, pattern in CATEGORY_RULES:
        if re.search(pattern, name, re.I):
            return category, bool(PROGRESSION_RE.search(name))
    return "other", bool(PROGRESSION_RE.search(name))


def inspect_jar(path: Path) -> dict:
    items = defaultdict(set)
    namespaces = set()
    mod_ids = set()
    evidence = defaultdict(set)
    with zipfile.ZipFile(path) as jar:
        names = set(jar.namelist())
        for name in names:
            parts = name.split("/")
            if len(parts) > 1 and parts[0] in ("assets", "data"):
                namespaces.add(parts[1])
        for metadata in ("META-INF/mods.toml", "META-INF/neoforge.mods.toml"):
            if metadata in names:
                content = jar.read(metadata).decode("utf-8", "replace")
                try:
                    metadata_toml = tomllib.loads(content)
                    mod_ids.update(mod.get("modId", "") for mod in metadata_toml.get("mods", []))
                except (tomllib.TOMLDecodeError, AttributeError):
                    # Some legacy metadata is not fully TOML-compatible; inspect only its [ [mods] ] blocks.
                    for block in re.split(r"(?m)^\s*\[\[", content)[1:]:
                        if block.startswith("mods"):
                            match = re.search(r"(?m)^\s*modId\s*=\s*\"([^\"]+)\"", block)
                            if match:
                                mod_ids.add(match.group(1))
        if "fabric.mod.json" in names:
            try:
                mod_ids.add(json.loads(jar.read("fabric.mod.json")).get("id", ""))
            except (ValueError, TypeError):
                pass
        for name in names:
            candidate = None
            source = None
            if name.startswith("assets/") and "/models/item/" in name and name.endswith(".json"):
                namespace, relative = name[len("assets/"):].split("/models/item/", 1)
                candidate, source = f"{namespace}:{relative[:-5]}", "item_model_path"
            elif name.startswith("data/") and "/recipes/" in name and name.endswith(".json"):
                namespace, relative = name[len("data/"):].split("/recipes/", 1)
                try:
                    recipe = json.loads(jar.read(name))
                    result = recipe.get("result")
                    if isinstance(result, dict):
                        candidate = result.get("id") or result.get("item")
                    elif isinstance(result, str):
                        candidate = result
                    if candidate and ":" not in candidate:
                        candidate = f"{namespace}:{candidate}"
                    source = f"recipe_result:{relative}"
                except (ValueError, TypeError):
                    pass
            elif name.startswith("data/") and "/tags/items/" in name and name.endswith(".json"):
                namespace, relative = name[len("data/"):].split("/tags/items/", 1)
                try:
                    tag = json.loads(jar.read(name))
                    for value in tag.get("values", []):
                        raw = value.get("id") if isinstance(value, dict) else value
                        if isinstance(raw, str) and not raw.startswith("#"):
                            if ":" not in raw:
                                raw = f"{namespace}:{raw}"
                            if ID_RE.match(raw):
                                items[raw].add("item_tag_member")
                except (ValueError, TypeError):
                    pass
            if candidate and ID_RE.match(candidate):
                items[candidate].add(source)
    catalog = []
    for item_id, sources in sorted(items.items()):
        category, progression = classify(item_id)
        catalog.append({
            "id": item_id,
            "category": category,
            "progression_sensitive_candidate": progression,
            "registry_verified": False,
            "verification_note": "Static JAR resource reference; validate against the loaded Forge item registry.",
            "evidence": sorted(sources),
            "emc_review": "undecided",
        })
    return {
        "jar": path.name,
        "mod_ids_from_metadata": sorted(x for x in mod_ids if x),
        "namespaces_from_resources": sorted(namespaces),
        "item_count": len(catalog),
        "items": catalog,
    }


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("jars", nargs="+", type=Path, help="Mod JAR paths or directories to scan")
    parser.add_argument("--output", type=Path, default=Path("chemcraft_item_catalog.json"))
    args = parser.parse_args()
    paths = []
    for entry in args.jars:
        if entry.is_dir():
            paths.extend(sorted(entry.glob("*.jar")))
        else:
            paths.append(entry)
    results = [inspect_jar(path) for path in paths]
    output = {"generated_by": "tools/jar_item_catalog.py", "whitelist_generated": False, "jars_inspected": len(results), "jars": results}
    args.output.write_text(json.dumps(output, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {args.output}: {len(results)} JARs, {sum(j['item_count'] for j in results)} static item candidates; no whitelist entries created.")


if __name__ == "__main__":
    main()
