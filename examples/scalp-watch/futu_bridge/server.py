#!/usr/bin/env python3
import hmac
import json
import os
import re
import sys
from datetime import datetime, timedelta, timezone
from zoneinfo import ZoneInfo
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

SYMBOL_RE = re.compile(r"^(?:\d{4,6}\.(?:TW|TWO)|[A-Z][A-Z0-9.-]{0,11}\.(?:US))$")
MAX_BODY = 16 * 1024
MAX_SYMBOLS = 8


class BridgeError(Exception):
    def __init__(self, message, status=400):
        super().__init__(message)
        self.status = status


def environment(name, default=""):
    return os.environ.get(name, default).strip()


def valid_symbols(values):
    if not isinstance(values, list) or not values or len(values) > MAX_SYMBOLS:
        raise BridgeError("invalid-symbols", 422)
    symbols = [str(value).upper() for value in values]
    if not all(SYMBOL_RE.fullmatch(symbol) for symbol in symbols):
        raise BridgeError("invalid-symbols", 422)
    return symbols


def futu_code(symbol):
    code, market = symbol.split(".", 1)
    return f"US.{code}" if market == "US" else f"TW.{code}"


def market_timezone(symbol):
    return ZoneInfo("America/New_York") if symbol.endswith(".US") else ZoneInfo("Asia/Taipei")


def parse_minute(value, symbol):
    parsed = datetime.fromisoformat(str(value).replace("Z", "+00:00"))
    market_tz = market_timezone(symbol)
    if parsed.tzinfo is None:
        parsed = parsed.replace(tzinfo=market_tz)
    return parsed.astimezone(market_tz)


def normalize_rows(frame, symbol):
    bars = []
    records = frame.to_dict(orient="records") if hasattr(frame, "to_dict") else list(frame)
    for row in records:
        timestamp = row.get("time_key")
        if timestamp is None:
            continue
        local = parse_minute(timestamp, symbol)
        try:
            bar = {
                "time": local.isoformat(timespec="seconds"),
                "minute": local.hour * 60 + local.minute,
                "open": float(row["open"]),
                "high": float(row["high"]),
                "low": float(row["low"]),
                "close": float(row["close"]),
                "volume": float(row["volume"]),
            }
        except (KeyError, TypeError, ValueError):
            raise BridgeError("futu-invalid-bar", 502)
        if not (bar["high"] >= bar["low"] >= 0
                and bar["low"] <= bar["close"] <= bar["high"]
                and bar["volume"] >= 0):
            raise BridgeError("futu-invalid-bar", 502)
        bars.append(bar)
    bars.sort(key=lambda item: item["minute"])
    return {"symbol": symbol, "day": bars[-1]["time"][:10] if bars else "", "bars": bars}


class FutuClient:
    def __init__(self):
        try:
            from futu import AuType, KLType, OpenQuoteContext, RET_OK
        except ImportError as exc:
            raise BridgeError("futu-api-not-installed", 503) from exc
        self.ret_ok = RET_OK
        self.kl_type = KLType.K_1M
        self.autype = AuType.QFQ
        self.context = OpenQuoteContext(
            host=environment("FUTU_OPEND_HOST", "127.0.0.1"),
            port=int(environment("FUTU_OPEND_PORT", "11111")),
        )

    def close(self):
        self.context.close()

    def snapshot_previous_close(self, code):
        ret, frame = self.context.get_market_snapshot([code])
        if ret != self.ret_ok or frame is None or frame.empty:
            raise BridgeError("futu-snapshot-unavailable", 502)
        return float(frame.iloc[0]["prev_close_price"])

    def current_bars(self, code):
        symbol = str(code).replace("US.", "") + (".US" if str(code).startswith("US.") else ".TW")
        result = self.context.get_cur_kline(
            code=code,
            num=1000,
            ktype=self.kl_type,
            autype=self.autype,
        )
        ret, frame = result[0], result[1]
        if ret != self.ret_ok or frame is None:
            raise BridgeError("futu-market-unavailable", 502)
        today = datetime.now(market_timezone(symbol)).strftime("%Y-%m-%d")
        return frame[frame["time_key"].astype(str).str.startswith(today)]

    def datasets(self, symbols):
        datasets = []
        for symbol in symbols:
            code = futu_code(symbol)
            dataset = normalize_rows(self.current_bars(code), symbol)
            dataset["prevClose"] = self.snapshot_previous_close(code)
            datasets.append(dataset)
        return datasets


class FutuHandler(BaseHTTPRequestHandler):
    server_version = "ScalpWatchFutuBridge/1.0"

    def log_message(self, fmt, *args):
        sys.stderr.write(f"{self.address_string()} {fmt % args}\n")

    def reply(self, status, body):
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("content-type", "application/json; charset=utf-8")
        self.send_header("cache-control", "no-store")
        self.send_header("x-content-type-options", "nosniff")
        self.send_header("content-length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def authorized(self):
        token = environment("FUTU_BRIDGE_TOKEN")
        if not token:
            return False
        supplied = self.headers.get("authorization", "")
        expected = f"Bearer {token}"
        return hmac.compare_digest(supplied, expected)

    def do_GET(self):
        if self.path == "/health":
            self.reply(200, {"ok": True, "provider": "futu", "opend": bool(environment("FUTU_OPEND_HOST", "127.0.0.1"))})
            return
        self.reply(404, {"ok": False, "error": "not-found"})

    def do_POST(self):
        if self.path != "/v1/bars":
            self.reply(404, {"ok": False, "error": "not-found"})
            return
        if not self.authorized():
            self.reply(401, {"ok": False, "error": "auth-required"})
            return
        try:
            length = int(self.headers.get("content-length", "0"))
            if length > MAX_BODY:
                raise BridgeError("payload-too-large", 413)
            if self.headers.get("content-type", "").split(";", 1)[0] != "application/json":
                raise BridgeError("content-type-must-be-json", 415)
            payload = json.loads(self.rfile.read(length))
            symbols = valid_symbols(payload.get("symbols"))
            client = FutuClient()
            try:
                datasets = client.datasets(symbols)
            finally:
                client.close()
            self.reply(200, {"datasets": datasets, "provider": "futu"})
        except BridgeError as exc:
            self.reply(exc.status, {"ok": False, "error": str(exc)})
        except (json.JSONDecodeError, ValueError):
            self.reply(400, {"ok": False, "error": "invalid-json"})
        except Exception:
            self.reply(502, {"ok": False, "error": "futu-market-unavailable"})


def main():
    if not environment("FUTU_BRIDGE_TOKEN"):
        raise SystemExit("FUTU_BRIDGE_TOKEN is required")
    host = environment("FUTU_BRIDGE_BIND", "127.0.0.1")
    port = int(environment("FUTU_BRIDGE_PORT", "8799"))
    server = ThreadingHTTPServer((host, port), FutuHandler)
    print(f"Futu bridge listening on http://{host}:{port}", flush=True)
    try:
        server.serve_forever()
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
