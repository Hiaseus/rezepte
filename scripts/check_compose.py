"""Statische Compose-Isolationsprüfung; Docker-Engine wird nicht benötigt."""

import json
import os
from pathlib import Path
import subprocess
import unittest

ROOT = Path(__file__).resolve().parent.parent


def configuration(project, filename, omit_app_port=False):
    env = os.environ.copy()
    env.update({
        "COMPOSE_DISABLE_ENV_FILE": "1",
        "DB_NAME": "testdb",
        "DB_USER": "testuser",
        "DB_PASSWORD": "testplaceholder",
        "APP_BIND": "127.0.0.1",
        "APP_PORT": "8080",
        "TEST_APP_PORT": "18080",
        "DB_PORT": "15432",
    })
    if omit_app_port:
        env.pop("APP_PORT")
    output = subprocess.check_output(
        ["docker", "compose", "-p", project, "-f", filename,
         "config", "--format", "json"],
        cwd=ROOT, env=env, text=True,
    )
    return json.loads(output)


class ComposeIsolationTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.prod = configuration("wochenplan", "compose.yml")
        cls.test = configuration("wochenplan-test", "compose.test.yml")
        cls.local = configuration("wochenplan-local-db", "compose.local.yml")

    def test_local_database_is_host_accessible_and_isolated(self):
        self.assertEqual(set(self.local["services"]), {"db"})
        ports = self.local["services"]["db"]["ports"]
        self.assertEqual(len(ports), 1)
        self.assertEqual(ports[0]["host_ip"], "127.0.0.1")
        self.assertEqual(str(ports[0]["published"]), "15432")
        self.assertEqual(ports[0]["target"], 5432)
        volume = self.local["volumes"]["local_postgres_data"]["name"]
        for config in (self.prod, self.test):
            self.assertNotIn(volume, [v["name"] for v in config["volumes"].values()])
            self.assertNotEqual(
                self.local["networks"]["default"]["name"],
                config["networks"]["default"]["name"],
            )

    def test_test_port_is_loopback_only(self):
        ports = self.test["services"]["app"]["ports"]
        self.assertEqual(len(ports), 1)
        self.assertEqual(ports[0]["host_ip"], "127.0.0.1")
        self.assertEqual(str(ports[0]["published"]), "18080")

    def test_production_app_defaults_to_port_80(self):
        config = configuration("wochenplan", "compose.yml", omit_app_port=True)
        ports = config["services"]["app"]["ports"]
        self.assertEqual(ports[0]["host_ip"], "127.0.0.1")
        self.assertEqual(str(ports[0]["published"]), "80")
        self.assertEqual(ports[0]["target"], 8080)

    def test_production_port_can_be_overridden(self):
        ports = self.prod["services"]["app"]["ports"]
        self.assertEqual(str(ports[0]["published"]), "8080")

    def test_profiles_use_separate_databases_and_exclusive_app_name(self):
        dev = self.test["services"]["app"]
        prd = self.prod["services"]["app"]
        self.assertEqual(dev["environment"]["SPRING_PROFILES_ACTIVE"], "DEV")
        self.assertEqual(prd["environment"]["SPRING_PROFILES_ACTIVE"], "PRD")
        self.assertEqual(dev["environment"]["DEV_DB_HOST"], "db")
        self.assertEqual(prd["environment"]["PRD_DB_HOST"], "db")
        self.assertEqual(dev["container_name"], prd["container_name"])

    def test_databases_are_not_published(self):
        for config in (self.prod, self.test):
            self.assertFalse(config["services"]["db"].get("ports"))

    def test_volumes_and_networks_are_distinct(self):
        prod_volume = self.prod["volumes"]["postgres_data"]["name"]
        test_volume = self.test["volumes"]["test_postgres_data"]["name"]
        self.assertNotEqual(prod_volume, test_volume)
        self.assertNotEqual(
            self.prod["networks"]["default"]["name"],
            self.test["networks"]["default"]["name"],
        )


if __name__ == "__main__":
    unittest.main()
