"""Generate fictional CSV statements for the local performance benchmark."""

import argparse
from pathlib import Path


def statement(size: int, batch: str) -> bytes:
    header = "posted_on,purchase_on,description,amount,kind,reference\n"
    purchases = "".join(
        f"2026-02-10,2026-02-10,Synthetic Studio,100.00,PURCHASE,QA-{batch}-{row:05d}\n"
        for row in range(size - 1)
    )
    credit = f"2026-03-02,,Synthetic credit,-10.00,CASHBACK_CREDIT,QA-{batch}-CREDIT\n"
    return (header + purchases + credit).encode("utf-8")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path, help="Directory for generated synthetic CSVs")
    output = parser.parse_args().output
    output.mkdir(parents=True, exist_ok=True)
    for name, size, batch in [
        ("100.csv", 100, "100"),
        ("1000.csv", 1000, "1000"),
        ("10000-row-limit.csv", 10000, "oversize-rows"),
        *((f"10000-part-{part + 1:02}.csv", 1000, f"part{part}") for part in range(10)),
    ]:
        (output / name).write_bytes(statement(size, batch))


if __name__ == "__main__":
    main()
