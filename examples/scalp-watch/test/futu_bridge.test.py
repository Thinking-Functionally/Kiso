import importlib.util
import os
import unittest
from pathlib import Path

SPEC = importlib.util.spec_from_file_location(
    "futu_bridge_server",
    Path(__file__).parents[1] / "futu_bridge" / "server.py",
)
SERVER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(SERVER)


class FutuBridgeTests(unittest.TestCase):
    def test_validates_and_maps_taiwan_symbols(self):
        self.assertEqual(SERVER.valid_symbols(["2330.tw", "6488.TWO"]), ["2330.TW", "6488.TWO"])
        self.assertEqual(SERVER.futu_code("2330.TW"), "TW.2330")
        self.assertEqual(SERVER.futu_code("6488.TWO"), "TW.6488")
        self.assertEqual(SERVER.futu_code("AAPL.US"), "US.AAPL")
        self.assertEqual(SERVER.futu_code("BRK-B.US"), "US.BRK-B")
        with self.assertRaises(SERVER.BridgeError):
            SERVER.valid_symbols(["https://169.254.169.254"])

    def test_normalizes_futu_rows_to_worker_contract(self):
        rows = [
            {
                "time_key": "2026-11-19 09:01:00",
                "open": 100,
                "high": 102,
                "low": 99,
                "close": 101,
                "volume": 1000,
            }
        ]
        result = SERVER.normalize_rows(rows, "2330.TW")
        self.assertEqual(result["symbol"], "2330.TW")
        self.assertEqual(result["day"], "2026-11-19")
        self.assertEqual(result["bars"][0]["minute"], 541)
        self.assertEqual(result["bars"][0]["close"], 101.0)

    def test_normalizes_us_market_minutes_in_new_york_time(self):
        result = SERVER.normalize_rows(
            [{"time_key": "2026-11-19 09:30:00", "open": 270, "high": 271, "low": 269, "close": 270.5, "volume": 500}],
            "AAPL.US",
        )
        self.assertEqual(result["bars"][0]["minute"], 570)

    def test_rejects_malformed_bars(self):
        with self.assertRaises(SERVER.BridgeError) as raised:
            SERVER.normalize_rows(
                [{"time_key": "2026-11-19 09:01:00", "open": 100, "high": 99, "low": 101, "close": 100, "volume": 1}],
                "2330.TW",
            )
        self.assertEqual(str(raised.exception), "futu-invalid-bar")


if __name__ == "__main__":
    unittest.main()
