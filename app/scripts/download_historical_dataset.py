#!/usr/bin/env python3
"""
Reproducible 6-Exchange Historical OHLCV Downloader & Schema Auditor.

Fetches closed candles from Binance, OKX, KuCoin, Gate.io, MEXC, and Kraken
across all 5 supported timeframes (15m, 1h, 4h, 1d, 1w), writes immutable CSV
snapshots, records per-file & manifest SHA-256 checksums, and prints an explicit
6-exchange weekly (1w) and multi-timeframe audit matrix.

Zero third-party dependencies (Python 3 standard library only).
Never fabricates or coerces missing/zero volume to 1.0.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import math
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timezone
from pathlib import Path
from typing import Dict, List, Optional, Tuple

SUPPORTED_EXCHANGES = ("binance", "okx", "kucoin", "gate", "mexc", "kraken")
SUPPORTED_TIMEFRAMES = ("15m", "1h", "4h", "1d", "1w")
INTERVAL_SEC: Dict[str, int] = {
    "15m": 900,
    "1h": 3600,
    "4h": 14400,
    "1d": 86400,
    "1w": 604800,
}
DEFAULT_SYMBOLS = ("BTCUSDT", "ETHUSDT", "SOLUSDT", "BNBUSDT", "XRPUSDT", "LINKUSDT")
USER_AGENT = "StormSignalDatasetDownloader/1.0"


def utc_iso(ts_sec: int) -> str:
    return datetime.fromtimestamp(ts_sec, tz=timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def split_base_quote(symbol: str) -> Tuple[str, str]:
    s = symbol.upper().replace("-", "").replace("_", "")
    for q in ("USDT", "USDC", "USD"):
        if s.endswith(q) and len(s) > len(q):
            return s[: -len(q)], q
    raise ValueError(f"Unsupported symbol format: {symbol}")


def http_get_json(url: str, timeout: float = 12.0) -> object:
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        raw = resp.read().decode("utf-8")
    return json.loads(raw)


def parse_finite_pos(val: object) -> Optional[float]:
    try:
        x = float(val)  # type: ignore[arg-type]
    except (TypeError, ValueError):
        return None
    return x if math.isfinite(x) and x > 0.0 else None


def parse_finite_non_neg(val: object) -> Optional[float]:
    try:
        x = float(val)  # type: ignore[arg-type]
    except (TypeError, ValueError):
        return None
    return x if math.isfinite(x) and x >= 0.0 else None


def is_valid_candle(t: int, o: Optional[float], h: Optional[float], l: Optional[float], c: Optional[float], v: Optional[float]) -> bool:
    if t <= 0 or o is None or h is None or l is None or c is None or v is None:
        return False
    return h >= l and h >= max(o, c) and l <= min(o, c)


def fetch_binance(symbol: str, tf: str, max_bars: int, pause_s: float) -> List[Tuple[int, float, float, float, float, float]]:
    out: Dict[int, Tuple[int, float, float, float, float, float]] = {}
    end_ms: Optional[int] = None
    while len(out) < max_bars:
        limit = min(1000, max_bars - len(out) + 5)
        params = {"symbol": symbol.upper(), "interval": tf, "limit": str(limit)}
        if end_ms is not None:
            params["endTime"] = str(end_ms)
        url = f"https://data-api.binance.vision/api/v3/klines?{urllib.parse.urlencode(params)}"
        rows = http_get_json(url)
        if not isinstance(rows, list) or not rows:
            break
        added = 0
        oldest_ms: Optional[int] = None
        for r in rows:
            if not isinstance(r, list) or len(r) < 6:
                continue
            t_ms = int(r[0])
            t_sec = t_ms // 1000
            o, h, l, c, v = parse_finite_pos(r[1]), parse_finite_pos(r[2]), parse_finite_pos(r[3]), parse_finite_pos(r[4]), parse_finite_non_neg(r[5])
            if is_valid_candle(t_sec, o, h, l, c, v) and t_sec not in out:
                out[t_sec] = (t_sec, o, h, l, c, v)  # type: ignore[assignment]
                added += 1
            if oldest_ms is None or t_ms < oldest_ms:
                oldest_ms = t_ms
        if added == 0 or oldest_ms is None:
            break
        end_ms = oldest_ms - 1
        time.sleep(pause_s)
    return sorted(out.values(), key=lambda x: x[0])


def fetch_okx(symbol: str, tf: str, max_bars: int, pause_s: float) -> List[Tuple[int, float, float, float, float, float]]:
    base, quote = split_base_quote(symbol)
    inst_id = f"{base}-{quote}"
    bar_map = {"15m": "15m", "1h": "1H", "4h": "4H", "1d": "1D", "1w": "1Wutc"}
    bar = bar_map[tf]
    out: Dict[int, Tuple[int, float, float, float, float, float]] = {}
    after_ms: Optional[int] = None
    page = 0
    while len(out) < max_bars and page < 40:
        if page == 0:
            url = f"https://www.okx.com/api/v5/market/candles?instId={inst_id}&bar={bar}&limit=300"
        else:
            url = f"https://www.okx.com/api/v5/market/history-candles?instId={inst_id}&bar={bar}&limit=100&after={after_ms}"
        body = http_get_json(url)
        rows = body.get("data", []) if isinstance(body, dict) else []
        if not rows:
            break
        added = 0
        oldest_ms: Optional[int] = None
        for r in rows:
            if not isinstance(r, list) or len(r) < 6:
                continue
            t_ms = int(r[0])
            t_sec = t_ms // 1000
            o, h, l, c, v = parse_finite_pos(r[1]), parse_finite_pos(r[2]), parse_finite_pos(r[3]), parse_finite_pos(r[4]), parse_finite_non_neg(r[5])
            if is_valid_candle(t_sec, o, h, l, c, v) and t_sec not in out:
                out[t_sec] = (t_sec, o, h, l, c, v)  # type: ignore[assignment]
                added += 1
            if oldest_ms is None or t_ms < oldest_ms:
                oldest_ms = t_ms
        if added == 0 or oldest_ms is None:
            break
        after_ms = oldest_ms
        page += 1
        time.sleep(pause_s)
    return sorted(out.values(), key=lambda x: x[0])


def fetch_kucoin(symbol: str, tf: str, max_bars: int, pause_s: float) -> List[Tuple[int, float, float, float, float, float]]:
    base, quote = split_base_quote(symbol)
    k_sym = f"{base}-{quote}"
    type_map = {"15m": "15min", "1h": "1hour", "4h": "4hour", "1d": "1day", "1w": "1week"}
    k_type = type_map[tf]
    out: Dict[int, Tuple[int, float, float, float, float, float]] = {}
    end_at: Optional[int] = None
    page = 0
    while len(out) < max_bars and page < 25:
        params = {"symbol": k_sym, "type": k_type}
        if end_at is not None:
            params["endAt"] = str(end_at)
        url = f"https://api.kucoin.com/api/v1/market/candles?{urllib.parse.urlencode(params)}"
        body = http_get_json(url)
        rows = body.get("data", []) if isinstance(body, dict) else []
        if not rows:
            break
        added = 0
        oldest_sec: Optional[int] = None
        for r in rows:
            if not isinstance(r, list) or len(r) < 6:
                continue
            t_sec = int(r[0])
            # KuCoin format: [time, open, close, high, low, volume, turnover]
            o, c, h, l, v = parse_finite_pos(r[1]), parse_finite_pos(r[2]), parse_finite_pos(r[3]), parse_finite_pos(r[4]), parse_finite_non_neg(r[5])
            if is_valid_candle(t_sec, o, h, l, c, v) and t_sec not in out:
                out[t_sec] = (t_sec, o, h, l, c, v)  # type: ignore[assignment]
                added += 1
            if oldest_sec is None or t_sec < oldest_sec:
                oldest_sec = t_sec
        if added == 0 or oldest_sec is None:
            break
        end_at = oldest_sec - 1
        page += 1
        time.sleep(pause_s)
    return sorted(out.values(), key=lambda x: x[0])


def fetch_gate(symbol: str, tf: str, max_bars: int, pause_s: float) -> List[Tuple[int, float, float, float, float, float]]:
    base, quote = split_base_quote(symbol)
    pair = f"{base}_{quote}"
    out: Dict[int, Tuple[int, float, float, float, float, float]] = {}
    to_sec: Optional[int] = None
    page = 0
    while len(out) < max_bars and page < 25:
        limit = min(500, max_bars - len(out) + 5)
        params = {"currency_pair": pair, "interval": tf, "limit": str(limit)}
        if to_sec is not None:
            params["to"] = str(to_sec)
        url = f"https://api.gateio.ws/api/v4/spot/candlesticks?{urllib.parse.urlencode(params)}"
        rows = http_get_json(url)
        if not isinstance(rows, list) or not rows:
            break
        added = 0
        oldest_sec: Optional[int] = None
        for r in rows:
            if not isinstance(r, list) or len(r) < 7:
                continue
            t_sec = int(r[0])
            # Gate spot format: [time, quote_vol, close, high, low, open, base_vol]
            c, h, l, o = parse_finite_pos(r[2]), parse_finite_pos(r[3]), parse_finite_pos(r[4]), parse_finite_pos(r[5])
            v = parse_finite_non_neg(r[6])
            if v is None and c is not None:
                qv = parse_finite_non_neg(r[1])
                v = (qv / c) if qv is not None else None
            if is_valid_candle(t_sec, o, h, l, c, v) and t_sec not in out:
                out[t_sec] = (t_sec, o, h, l, c, v)  # type: ignore[assignment]
                added += 1
            if oldest_sec is None or t_sec < oldest_sec:
                oldest_sec = t_sec
        if added == 0 or oldest_sec is None:
            break
        to_sec = oldest_sec - 1
        page += 1
        time.sleep(pause_s)
    return sorted(out.values(), key=lambda x: x[0])


def fetch_mexc(symbol: str, tf: str, max_bars: int, pause_s: float) -> List[Tuple[int, float, float, float, float, float]]:
    m_int = "60m" if tf == "1h" else ("1W" if tf == "1w" else tf)
    out: Dict[int, Tuple[int, float, float, float, float, float]] = {}
    end_ms: Optional[int] = None
    page = 0
    while len(out) < max_bars and page < 25:
        limit = min(500, max_bars - len(out) + 5)
        params = {"symbol": symbol.upper(), "interval": m_int, "limit": str(limit)}
        if end_ms is not None:
            params["endTime"] = str(end_ms)
        url = f"https://api.mexc.com/api/v3/klines?{urllib.parse.urlencode(params)}"
        rows = http_get_json(url)
        if not isinstance(rows, list) or not rows:
            break
        added = 0
        oldest_ms: Optional[int] = None
        for r in rows:
            if not isinstance(r, list) or len(r) < 6:
                continue
            t_ms = int(r[0])
            t_sec = t_ms // 1000
            o, h, l, c, v = parse_finite_pos(r[1]), parse_finite_pos(r[2]), parse_finite_pos(r[3]), parse_finite_pos(r[4]), parse_finite_non_neg(r[5])
            if is_valid_candle(t_sec, o, h, l, c, v) and t_sec not in out:
                out[t_sec] = (t_sec, o, h, l, c, v)  # type: ignore[assignment]
                added += 1
            if oldest_ms is None or t_ms < oldest_ms:
                oldest_ms = t_ms
        if added == 0 or oldest_ms is None:
            break
        end_ms = oldest_ms - 1
        page += 1
        time.sleep(pause_s)
    return sorted(out.values(), key=lambda x: x[0])


def fetch_kraken(symbol: str, tf: str, max_bars: int, _pause_s: float) -> List[Tuple[int, float, float, float, float, float]]:
    base, quote = split_base_quote(symbol)
    k_base = {"BTC": "XBT", "DOGE": "XDG"}.get(base, base)
    pair = f"{k_base}{quote}"
    int_map = {"15m": 15, "1h": 60, "4h": 240, "1d": 1440, "1w": 10080}
    url = f"https://api.kraken.com/0/public/OHLC?pair={pair}&interval={int_map[tf]}"
    body = http_get_json(url)
    res = body.get("result", {}) if isinstance(body, dict) else {}
    data_key = next((k for k in res.keys() if k != "last"), None)
    if data_key is None:
        return []
    rows = res[data_key]
    out: Dict[int, Tuple[int, float, float, float, float, float]] = {}
    for r in rows:
        if not isinstance(r, list) or len(r) < 7:
            continue
        t_sec = int(r[0])
        o, h, l, c, v = parse_finite_pos(r[1]), parse_finite_pos(r[2]), parse_finite_pos(r[3]), parse_finite_pos(r[4]), parse_finite_non_neg(r[6])
        if is_valid_candle(t_sec, o, h, l, c, v):
            out[t_sec] = (t_sec, o, h, l, c, v)  # type: ignore[assignment]
    vals = sorted(out.values(), key=lambda x: x[0])
    return vals[-max_bars:]


FETCHERS = {
    "binance": fetch_binance,
    "okx": fetch_okx,
    "kucoin": fetch_kucoin,
    "gate": fetch_gate,
    "mexc": fetch_mexc,
    "kraken": fetch_kraken,
}


def check_weekly_aligned(candles: List[Tuple[int, float, float, float, float, float]]) -> bool:
    if not candles:
        return False
    # Unix epoch 1970-01-01 was Thursday. Monday 00:00 UTC has weekday() == 0 and sec-of-day == 0.
    return all(
        datetime.fromtimestamp(c[0], tz=timezone.utc).weekday() == 0 and (c[0] % 86400 == 0)
        for c in candles
    )


def write_csv(path: Path, candles: List[Tuple[int, float, float, float, float, float]]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["time_sec", "open", "high", "low", "close", "volume"])
        for t, o, h, l, c, v in candles:
            w.writerow([t, f"{o:.10g}", f"{h:.10g}", f"{l:.10g}", f"{c:.10g}", f"{v:.10g}"])


def audit_manifest_dir(manifest_path: Path) -> int:
    data = json.loads(manifest_path.read_text(encoding="utf-8"))
    base_dir = manifest_path.parent
    files = data.get("files", [])
    failures = 0
    print(f"=== AUDIT MANIFEST: {manifest_path} ({len(files)} entries) ===")
    for entry in files:
        rel = entry["relativePath"]
        fp = base_dir / rel
        if not fp.exists():
            print(f"  [MISSING] {rel}")
            failures += 1
            continue
        actual_hash = sha256_file(fp)
        if actual_hash != entry["sha256"]:
            print(f"  [HASH_MISMATCH] {rel}: expected={entry['sha256'][:12]} actual={actual_hash[:12]}")
            failures += 1
            continue
        print(
            f"  [OK] {entry['exchange']:7s} {entry['symbol']:8s} {entry['timeframe']:3s} "
            f"bars={entry['barCount']:4d} weeklyAligned={entry.get('weeklyAligned', 'n/a')} "
            f"zeroVol={entry.get('zeroVolumeCount', 0)} sha256={actual_hash[:12]}"
        )
    print(f"AUDIT RESULT: {'PASS' if failures == 0 else 'FAIL'} ({failures} failures)")
    return 0 if failures == 0 else 1


def main() -> int:
    parser = argparse.ArgumentParser(description="Download & SHA-256 pin 6-exchange OHLCV history.")
    parser.add_argument("--out", type=Path, default=Path("datasets/storm_snapshot"), help="Output snapshot directory")
    parser.add_argument("--exchanges", default=",".join(SUPPORTED_EXCHANGES), help="Comma-separated exchanges")
    parser.add_argument("--timeframes", default=",".join(SUPPORTED_TIMEFRAMES), help="Comma-separated timeframes")
    parser.add_argument("--symbols", default=",".join(DEFAULT_SYMBOLS), help="Comma-separated USDT symbols")
    parser.add_argument("--max-bars", type=int, default=500, help="Target closed bars per symbol/timeframe")
    parser.add_argument("--pause", type=float, default=0.25, help="Seconds between paginated HTTP requests")
    parser.add_argument("--audit-only", type=Path, default=None, help="Verify an existing manifest.json offline")
    args = parser.parse_args()

    if args.audit_only is not None:
        return audit_manifest_dir(args.audit_only)

    exchanges = [e.strip().lower() for e in args.exchanges.split(",") if e.strip()]
    timeframes = [t.strip().lower() for t in args.timeframes.split(",") if t.strip()]
    symbols = [s.strip().upper() for s in args.symbols.split(",") if s.strip()]
    for e in exchanges:
        if e not in SUPPORTED_EXCHANGES:
            print(f"Unsupported exchange: {e}", file=sys.stderr)
            return 2
    for tf in timeframes:
        if tf not in SUPPORTED_TIMEFRAMES:
            print(f"Unsupported timeframe: {tf}", file=sys.stderr)
            return 2

    now_sec = int(time.time())
    manifest_files: List[dict] = []
    audit_matrix: List[Tuple[str, str, str, str, int, str]] = []

    for ex in exchanges:
        fetcher = FETCHERS[ex]
        for sym in symbols:
            for tf in timeframes:
                step_sec = INTERVAL_SEC[tf]
                try:
                    raw = fetcher(sym, tf, args.max_bars, args.pause)
                    closed = [c for c in raw if c[0] + step_sec <= now_sec]
                    if not closed:
                        audit_matrix.append((ex, sym, tf, "EMPTY", 0, "no closed bars"))
                        continue
                    rel_path = f"{ex}/{sym}_{tf}.csv"
                    full_path = args.out / rel_path
                    write_csv(full_path, closed)
                    digest = sha256_file(full_path)
                    zero_vol = sum(1 for c in closed if c[5] == 0.0)
                    weekly_ok = check_weekly_aligned(closed) if tf == "1w" else None
                    manifest_files.append(
                        {
                            "exchange": ex,
                            "symbol": sym,
                            "timeframe": tf,
                            "relativePath": rel_path,
                            "sha256": digest,
                            "barCount": len(closed),
                            "firstTimeSec": closed[0][0],
                            "lastTimeSec": closed[-1][0],
                            "firstUtc": utc_iso(closed[0][0]),
                            "lastUtc": utc_iso(closed[-1][0]),
                            "missingVolumeCount": 0,
                            "zeroVolumeCount": zero_vol,
                            "weeklyAligned": weekly_ok,
                        }
                    )
                    note = f"{utc_iso(closed[0][0])}..{utc_iso(closed[-1][0])}"
                    if tf == "1w":
                        note += f" weeklyMonUtc={weekly_ok}"
                    audit_matrix.append((ex, sym, tf, "OK", len(closed), note))
                except (urllib.error.URLError, TimeoutError, ValueError, KeyError, json.JSONDecodeError) as err:
                    audit_matrix.append((ex, sym, tf, "ERROR", 0, str(err)[:120]))

    payload_for_hash = json.dumps(manifest_files, sort_keys=True, separators=(",", ":")).encode("utf-8")
    manifest = {
        "schemaVersion": 1,
        "createdAtUtc": utc_iso(now_sec),
        "exchanges": exchanges,
        "symbols": symbols,
        "timeframes": timeframes,
        "filesCount": len(manifest_files),
        "manifestSha256": sha256_bytes(payload_for_hash),
        "files": manifest_files,
    }
    args.out.mkdir(parents=True, exist_ok=True)
    manifest_path = args.out / "manifest.json"
    manifest_path.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")

    print("\n=== 6-EXCHANGE MULTI-TIMEFRAME & WEEKLY AUDIT MATRIX ===")
    for ex, sym, tf, status, count, note in audit_matrix:
        print(f"{ex:8s} | {sym:8s} | {tf:3s} | {status:6s} | bars={count:4d} | {note}")
    print(f"\nManifest saved: {manifest_path}")
    print(f"Manifest SHA-256: {manifest['manifestSha256']}")
    print(f"Run benchmark: ./gradlew :app:testDebugUnitTest -DdatasetManifest={manifest_path.resolve()}")
    return 0 if manifest_files else 1


if __name__ == "__main__":
    raise SystemExit(main())
