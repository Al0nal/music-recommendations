"""Apply a fixture variant in the isolated database created by the comparison script."""

import json
import sys

import psycopg

from .test_recommendations import FIXTURE, apply_scenario


def main():
    fixture = json.loads(FIXTURE.read_text(encoding="utf-8"))
    scenario = next(case for case in fixture["scenarios"] if case["name"] == sys.argv[1])
    with psycopg.connect(connect_timeout=5) as connection:
        apply_scenario(connection, scenario)


if __name__ == "__main__":
    main()
