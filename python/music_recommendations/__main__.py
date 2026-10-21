import argparse
import json
import sys
from datetime import UTC, datetime

import psycopg

from .algorithm import recommend
from .storage import HISTORY_WINDOW, read_inputs


def user_id_arg(value):
    try:
        user_id = int(value)
    except ValueError:
        raise argparse.ArgumentTypeError("ID слушателя должен быть целым числом.") from None
    if not 1 <= user_id <= 2**63 - 1:
        raise argparse.ArgumentTypeError("ID слушателя должен быть положительным числом в диапазоне bigint.")
    return user_id


def as_of_arg(value):
    try:
        instant = datetime.fromisoformat(value)
        if instant.tzinfo is None:
            raise ValueError
        utc = instant.astimezone(UTC)
        if utc < datetime.min.replace(tzinfo=UTC) + HISTORY_WINDOW:
            raise ValueError
        return utc
    except (ValueError, OverflowError):
        raise argparse.ArgumentTypeError(
            "Укажите момент расчёта в формате ISO 8601 с часовым поясом, например 2026-12-14T12:00:00Z."
        ) from None


def main():
    parser = argparse.ArgumentParser(description="Сформировать одну подборку треков из PostgreSQL.")
    parser.add_argument("--user-id", type=user_id_arg, required=True, help="идентификатор слушателя")
    parser.add_argument("--as-of", type=as_of_arg, help="момент расчёта с часовым поясом")
    args = parser.parse_args()
    as_of = args.as_of or datetime.now(UTC)
    try:
        with psycopg.connect(connect_timeout=5) as connection:
            connection.isolation_level = psycopg.IsolationLevel.REPEATABLE_READ
            connection.read_only = True
            inputs = read_inputs(connection, args.user_id, as_of)
        print(json.dumps(recommend(*inputs), ensure_ascii=False))
    except (LookupError, ValueError, psycopg.Error) as error:
        print(f"Ошибка расчёта подборки. {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
