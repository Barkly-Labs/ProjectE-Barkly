import importlib.util
import json
import tempfile
import unittest
import zipfile
from pathlib import Path

MODULE_PATH = Path(__file__).with_name("jar_item_catalog.py")
SPEC = importlib.util.spec_from_file_location("jar_item_catalog", MODULE_PATH)
catalog = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(catalog)


class CatalogGeneratorTest(unittest.TestCase):
    def test_multiple_jars_generate_candidates_without_whitelisting(self):
        with tempfile.TemporaryDirectory() as directory:
            jars = []
            for modid, item in (("sample_a", "steel_ingot"), ("sample_b", "rocket_engine")):
                path = Path(directory) / f"{modid}.jar"
                with zipfile.ZipFile(path, "w") as jar:
                    jar.writestr("META-INF/mods.toml", f'[[mods]]\nmodId="{modid}"\n')
                    jar.writestr(f"assets/{modid}/models/item/{item}.json", "{}")
                jars.append(catalog.inspect_jar(path))
            self.assertEqual(2, len(jars))
            self.assertEqual("sample_a:steel_ingot", jars[0]["items"][0]["id"])
            self.assertEqual("ingots", jars[0]["items"][0]["category"])
            self.assertTrue(jars[1]["items"][0]["progression_sensitive_candidate"])
            self.assertFalse(jars[0]["items"][0]["registry_verified"])

    def test_metadata_item_tag_and_recipe_sources_are_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "sample.jar"
            with zipfile.ZipFile(path, "w") as jar:
                jar.writestr("META-INF/mods.toml", '[[mods]]\nmodId="sample"\n[[dependencies.sample]]\nmodId="forge"\n')
                jar.writestr("data/sample/recipes/ingot.json", json.dumps({"result": {"item": "sample:ingot"}}))
                jar.writestr("data/sample/tags/items/alloys.json", json.dumps({"values": ["sample:ingot"]}))
            result = catalog.inspect_jar(path)
            self.assertEqual(["sample"], result["mod_ids_from_metadata"])
            self.assertIn("recipe_result:ingot.json", result["items"][0]["evidence"])
            self.assertIn("item_tag_member", result["items"][0]["evidence"])


if __name__ == "__main__":
    unittest.main()
