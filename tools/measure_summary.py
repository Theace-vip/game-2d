# -*- coding: utf-8 -*-
"""Tinh chi so do tu tep CSV cua che do -Dbt05.measure.

Dung:
    py tools/measure_summary.py logs/measure-udp0-lan1.csv
    py tools/measure_summary.py logs/*.csv --window 60

--window N: chi lay N giay cuoi cua tep (mac dinh 60), dung de cat dung 60 giay do.
"""
import argparse
import csv
import glob
import os
import statistics
import sys


def load(path, window):
    rows = []
    with open(path, newline="", encoding="utf-8") as f:
        for row in csv.DictReader(f):
            try:
                rows.append({
                    "kind": row["kind"],
                    "seq": int(row["seq"]),
                    "t": int(row["t_ms"]),
                    "rtt": float(row["rtt_ms"]) if row["rtt_ms"] else None,
                    "gap": float(row["gap_ms"]) if row["gap_ms"] else None,
                })
            except (KeyError, ValueError):
                continue
    if not rows:
        return []
    end = max(r["t"] for r in rows)
    start = end - window * 1000
    return [r for r in rows if r["t"] >= start]


def stat(name, values, unit="ms"):
    if not values:
        print(f"  {name:28s} không có dữ liệu")
        return
    values = sorted(values)
    p95 = values[min(len(values) - 1, int(0.95 * len(values)))]
    print(f"  {name:28s} n={len(values):5d}  tb={statistics.mean(values):8.1f}  "
          f"nhỏ nhất={values[0]:7.1f}  lớn nhất={values[-1]:7.1f}  p95={p95:7.1f}  ({unit})")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("files", nargs="+", help="tep CSV (cho phep dung *.csv)")
    ap.add_argument("--window", type=int, default=60, help="so giay cuoi cua tep (mac dinh 60)")
    args = ap.parse_args()

    paths = []
    for pattern in args.files:
        found = glob.glob(pattern)
        paths.extend(found if found else [pattern])

    for path in paths:
        if not os.path.exists(path):
            print("Không thấy tệp:", path)
            continue
        rows = load(path, args.window)
        print(f"\n=== {os.path.basename(path)}  ({len(rows)} dòng trong {args.window} giây cuối)")

        ping_udp = [r for r in rows if r["kind"] == "udp_ping" and r["rtt"] is not None]
        ping_tcp = [r for r in rows if r["kind"] == "tcp_ping" and r["rtt"] is not None]
        states = [r for r in rows if r["kind"] == "state" and r["gap"] is not None]

        stat("UDP ping – RTT", [r["rtt"] for r in ping_udp])
        stat("TCP probe – RTT", [r["rtt"] for r in ping_tcp])
        stat("STATE – khoảng cách", [r["gap"] for r in states])

        if ping_udp:
            sent = max(r["seq"] for r in ping_udp)
            print(f"  UDP ping mất gói ước tính     {100.0 * (sent - len(ping_udp)) / sent:6.1f} %  "
                  f"(seq lớn nhất {sent}, nhận {len(ping_udp)})")
        if ping_tcp:
            sent = max(r["seq"] for r in ping_tcp)
            print(f"  TCP probe mất gói ước tính    {100.0 * (sent - len(ping_tcp)) / sent:6.1f} %  "
                  f"(seq lớn nhất {sent}, nhận {len(ping_tcp)})")
        if states:
            jumps = [r for r in states if r["gap"] > 200]
            print(f"  Số lần \"giật\" > 200 ms       {len(jumps):6d} lần")

    print("\nGhi các số trên vào bảng 2.1. Chạy 3 lần cho mỗi điều kiện, lấy trung bình 3 lần.")


if __name__ == "__main__":
    sys.exit(main())
