#!/usr/bin/env python3
"""
Randomised API test against a running Duck Store (default http://localhost:8080).

It keeps its own model of what the warehouse must contain and an independently written price
calculator, sends thousands of random requests (valid, invalid, retried, stale, concurrent) and
checks every response against them. Any mismatch, 5xx or malformed error is reported with the
request that caused it. Standard library only.

    python3 load-test/api_fuzz.py --ops 3000 --seed 7 [--base http://localhost:8080]
"""
import argparse
import json
import random
import string
import sys
import threading
import urllib.error
import urllib.request
import uuid
from concurrent.futures import ThreadPoolExecutor
from decimal import Decimal, ROUND_HALF_UP

COLORS = ["Red", "Green", "Yellow", "Black"]
SIZES = ["XLarge", "Large", "Medium", "Small", "XSmall"]
MODES = ["Land", "Air", "Sea"]
INT_MAX = 2_147_483_647
PACKAGE = {"XLarge": "Wood", "Large": "Wood", "Medium": "Cardboard", "Small": "Plastic", "XSmall": "Plastic"}
PACKAGE_RATE = {"Wood": Decimal("0.05"), "Cardboard": Decimal("-0.01"), "Plastic": Decimal("0.10")}
COUNTRY_RATE = {"US": Decimal("0.18"), "BO": Decimal("0.13"), "IN": Decimal("0.19")}
ISO_SAMPLE = ["US", "BO", "IN", "DE", "FR", "JP", "BR", "GB", "ZA", "AU"]


class Failure(Exception):
    pass


def to_json(value):
    """JSON with Decimals written as number literals (json.dumps would need floats or strings)."""
    if isinstance(value, bool):
        return "true" if value else "false"
    if value is None:
        return "null"
    if isinstance(value, (int, Decimal)):
        return str(value)
    if isinstance(value, str):
        return json.dumps(value)
    if isinstance(value, dict):
        return "{" + ",".join(json.dumps(k) + ":" + to_json(v) for k, v in value.items()) + "}"
    if isinstance(value, (list, tuple)):
        return "[" + ",".join(to_json(v) for v in value) + "]"
    raise TypeError(type(value))


class Api:
    def __init__(self, base):
        self.base = base.rstrip("/")
        self.calls = 0
        self.lock = threading.Lock()

    def send(self, method, path, body=None, headers=None, raw=None):
        data = raw if raw is not None else (to_json(body).encode() if body is not None else None)
        req = urllib.request.Request(self.base + path, data=data, method=method)
        if data is not None:
            req.add_header("Content-Type", "application/json")
        for k, v in (headers or {}).items():
            req.add_header(k, v)
        with self.lock:
            self.calls += 1
        try:
            with urllib.request.urlopen(req, timeout=30) as r:
                text = r.read().decode()
                return r.status, dict(r.headers), (json.loads(text, parse_float=Decimal) if text else None)
        except urllib.error.HTTPError as e:
            text = e.read().decode()
            try:
                parsed = json.loads(text, parse_float=Decimal) if text else None
            except ValueError:
                parsed = text
            return e.code, dict(e.headers), parsed


# ------------------------------------------------------------------ independent price calculator

def expected_quote(lots, color, size, quantity, country, mode):
    """lots: active (id, price, qty) for color/size. Returns (status, code_or_body)."""
    usable = sorted([l for l in lots if l[2] > 0], key=lambda l: (l[1], l[0]))
    if not usable:
        return 404, "NO_STOCK"
    available = sum(l[2] for l in usable)
    if available < quantity:
        return 409, "INSUFFICIENT_STOCK"
    remaining, taken = quantity, []
    for lot_id, price, qty in usable:
        t = min(remaining, qty)
        taken.append((lot_id, t, price))
        remaining -= t
        if remaining == 0:
            break
    base = sum(Decimal(t) * p for _, t, p in taken)
    package = PACKAGE[size]
    lines = [("BASE_COST", base)]
    if quantity > 100:
        lines.append(("VOLUME_DISCOUNT", base * Decimal("-0.20")))
    lines.append(("PACKAGE_" + package.upper(), base * PACKAGE_RATE[package]))
    code = country.strip().upper()
    code = "US" if code == "USA" else code
    lines.append(("DESTINATION_" + code if code in COUNTRY_RATE else "DESTINATION_OTHER",
                  base * COUNTRY_RATE.get(code, Decimal("0.15"))))
    if mode == "Sea":
        lines.append(("SHIPPING_SEA", Decimal("400.00")))
    elif mode == "Land":
        lines.append(("SHIPPING_LAND", Decimal("10.00") * quantity))
    else:
        air = Decimal("30.00") * quantity
        lines.append(("SHIPPING_AIR", air))
        if quantity > 1000:
            lines.append(("AIR_BULK_REDUCTION", air * Decimal("-0.15")))
    total = sum(a for _, a in lines).quantize(Decimal("0.01"), rounding=ROUND_HALF_UP)
    protections = {
        "Air": ["Polystyrene balls"] if package in ("Wood", "Cardboard") else ["Bubble-wrap bags"],
        "Land": ["Polystyrene balls"],
        "Sea": ["Moisture-absorbing beads", "Bubble-wrap bags"],
    }[mode]
    return 200, {"lines": lines, "total": total, "package": package, "protections": protections,
                 "lots": [(i, t) for i, t, _ in taken], "base": base, "country": code}


# ------------------------------------------------------------------ the model

class Model:
    def __init__(self):
        self.ducks = {}  # id -> dict(color,size,price,qty,version)

    def active_lot(self, color, size, price):
        for i, d in self.ducks.items():
            if d["color"] == color and d["size"] == size and d["price"] == price:
                return i
        return None

    def lots(self, color, size):
        return [(i, d["price"], d["qty"]) for i, d in self.ducks.items() if d["color"] == color and d["size"] == size]

    def listing(self, desc):
        items = sorted(self.ducks.items(), key=lambda kv: ((-kv[1]["qty"]) if desc else kv[1]["qty"], kv[0]))
        return [i for i, _ in items]


class Fuzzer:
    def __init__(self, api, seed):
        self.api = api
        self.rnd = random.Random(seed)
        self.model = Model()
        self.deleted = set()
        self.keys = []  # (key, body, status, response)
        self.stats = {}
        self.price_pool = [Decimal(p) for p in ("1.00", "2.50", "9.99", "10.00", "10.5", "12.00", "99999999.99", "0.01")]

    def bump(self, name):
        self.stats[name] = self.stats.get(name, 0) + 1

    def fail(self, what, request, status, body):
        raise Failure(f"{what}\n  request: {request}\n  status: {status}\n  body: {body}")

    def check_problem(self, request, status, headers, body, expected_status, expected_codes):
        ctype = headers.get("Content-Type", "")
        if status != expected_status or not isinstance(body, dict) or body.get("code") not in expected_codes:
            self.fail(f"expected {expected_status} {expected_codes}", request, status, body)
        if "problem+json" not in ctype or not body.get("traceId") or body.get("status") != status:
            self.fail("malformed problem details", request, status, body)
        text = json.dumps(body, default=str)
        for leak in ("Exception", "at com.", "org.postgresql", "SQL", "java."):
            if leak in text:
                self.fail(f"error body leaks '{leak}'", request, status, body)

    def sync(self):
        """Loads the starting state from the API (demo data)."""
        page, ids = 0, []
        while True:
            s, _, b = self.api.send("GET", f"/api/v1/ducks?size=100&page={page}")
            for d in b["items"]:
                self.model.ducks[d["id"]] = {"color": d["color"], "size": d["size"], "price": Decimal(d["unitPrice"]),
                                             "qty": d["quantity"], "version": d["version"]}
                ids.append(d["id"])
            if page + 1 >= b["totalPages"]:
                break
            page += 1

    # ---- random values

    def price(self):
        r = self.rnd.random()
        if r < 0.5:
            return self.rnd.choice(self.price_pool)
        return Decimal(self.rnd.randint(1, 9_999_999_999)) / 100

    def qty_add(self):
        return self.rnd.choice([1, 2, 99, 100, 101, 999, 1000, 1001, 1_000_000, self.rnd.randint(1, 1_000_000)])

    def any_id(self):
        pool = list(self.model.ducks) + list(self.deleted) + [999_999, 0, -1]
        return self.rnd.choice(pool)

    # ---- operations

    def op_add(self):
        color, size, price, qty = self.rnd.choice(COLORS), self.rnd.choice(SIZES), self.price(), self.qty_add()
        body = {"color": self.rnd.choice([color, color.lower(), color.upper()]), "size": size,
                "unitPrice": price, "quantity": qty}
        key = str(uuid.uuid4())
        req = ("POST /ducks", body)
        s, h, b = self.api.send("POST", "/api/v1/ducks", raw=to_json(body).encode(),
                                headers={"Idempotency-Key": key})
        existing = self.model.active_lot(color, size, price)
        if existing is not None and self.model.ducks[existing]["qty"] + qty > INT_MAX:
            self.check_problem(req, s, h, b, 422, {"QUANTITY_LIMIT"})
            self.bump("add_overflow")
            return
        if existing is not None:
            d = self.model.ducks[existing]
            d["qty"] += qty
            d["version"] += 1
            if s != 200 or b["id"] != existing or b["quantity"] != d["qty"] or b["merged"] is not True or b["version"] != d["version"]:
                self.fail("merge mismatch", req, s, b)
            self.bump("add_merged")
        else:
            if s != 201 or b["merged"] is not False or b["quantity"] != qty or Decimal(b["unitPrice"]) != price:
                self.fail("create mismatch", req, s, b)
            if b["id"] in self.model.ducks or b["id"] in self.deleted:
                self.fail("reused id", req, s, b)
            if h.get("Location") != f"/api/v1/ducks/{b['id']}" or h.get("ETag") != '"0"':
                self.fail("bad Location/ETag", req, s, h)
            self.model.ducks[b["id"]] = {"color": color, "size": size, "price": price, "qty": qty, "version": 0}
            self.bump("add_created")
        self.keys.append((key, body, s, b))

    def op_replay(self):
        if not self.keys:
            return
        key, body, status, first = self.rnd.choice(self.keys)
        same = self.rnd.random() < 0.7
        sent = dict(body) if same else {**body, "quantity": body["quantity"] % 1_000_000 + 1}
        req = ("POST /ducks replay", key, sent)
        s, h, b = self.api.send("POST", "/api/v1/ducks", raw=to_json(sent).encode(),
                                headers={"Idempotency-Key": self.rnd.choice([key, key.upper()])})
        if same:
            if s != status or b != first or h.get("Idempotent-Replayed") != "true":
                self.fail("replay mismatch", req, s, b)
            self.bump("replay_same")
        else:
            self.check_problem(req, s, h, b, 422, {"IDEMPOTENCY_KEY_REUSED"})
            self.bump("replay_reused")

    def op_add_invalid(self):
        good = {"color": "Red", "size": "Large", "unitPrice": 1, "quantity": 1}
        mutations = [
            ("color", "Blue"), ("color", 5), ("color", None), ("color", ""), ("size", "XXL"), ("size", []),
            ("unitPrice", 0), ("unitPrice", -1), ("unitPrice", "10"), ("unitPrice", Decimal("10.005")),
            ("unitPrice", 100_000_000), ("unitPrice", True), ("quantity", 0), ("quantity", -3),
            ("quantity", 1_000_001), ("quantity", Decimal("1.5")), ("quantity", "7"), ("quantity", 99_999_999_999),
            ("quantity", Decimal("10.0")), ("extra", 1), ("unitPrice", {}),
        ]
        field, value = self.rnd.choice(mutations)
        body = dict(good)
        if value is None and self.rnd.random() < 0.5:
            body.pop(field)
        else:
            body[field] = value
        req = ("POST /ducks invalid", body)
        s, h, b = self.api.send("POST", "/api/v1/ducks", raw=to_json(body).encode(),
                                headers={"Idempotency-Key": str(uuid.uuid4())})
        self.check_problem(req, s, h, b, 400, {"VALIDATION_FAILED", "MALFORMED_REQUEST"})
        self.bump("add_invalid")

    def op_garbage(self):
        choices = [
            ("POST", "/api/v1/ducks", b"{", {"Idempotency-Key": str(uuid.uuid4())}, 400),
            ("POST", "/api/v1/ducks", b'{"color":"Red","color":"Red"}', {"Idempotency-Key": str(uuid.uuid4())}, 400),
            ("POST", "/api/v1/ducks", json.dumps({"color": "Red", "size": "Large", "unitPrice": 1, "quantity": 1}).encode(),
             {"Idempotency-Key": self.rnd.choice(["", "nope", "1-2-3-4-5"])}, 400),
            ("POST", "/api/v1/ducks", b"x" * 20_000, {"Idempotency-Key": str(uuid.uuid4())}, 413),
            ("POST", "/api/v1/store/quotes", "".join(self.rnd.choices(string.printable, k=80)).encode(), {}, 400),
            ("GET", "/api/v1/ducks?size=" + self.rnd.choice(["0", "101", "x", "-1"]), None, {}, 400),
            ("GET", "/api/v1/ducks/" + self.rnd.choice(["abc", "1.5", "99999999999"]), None, {}, 400),
            ("DELETE", "/api/v1/ducks/zz", None, {}, 400),
            ("PATCH", "/api/v1/ducks/1", b"{}", {}, 405),
        ]
        method, path, raw, headers, expected = self.rnd.choice(choices)
        s, h, b = self.api.send(method, path, raw=raw, headers=headers)
        if s != expected or not isinstance(b, dict) or "code" not in b:
            self.fail(f"garbage expected {expected}", (method, path, raw[:60] if raw else None), s, b)
        self.bump("garbage")

    def op_edit(self):
        if not self.model.ducks:
            return
        duck_id = self.rnd.choice(list(self.model.ducks))
        d = self.model.ducks[duck_id]
        price = self.price() if self.rnd.random() < 0.6 else d["price"]
        qty = self.rnd.choice([0, 1, d["qty"], self.rnd.randint(0, INT_MAX), INT_MAX])
        kind = self.rnd.random()
        if kind < 0.15:
            version, expect = max(0, d["version"] - 1 - self.rnd.randint(0, 2)), "stale"
            if version == d["version"]:
                version, expect = d["version"] + 5, "stale"
        elif kind < 0.2:
            version, expect = None, "missing"
        else:
            version, expect = d["version"], "ok"
        headers = {} if version is None else {"If-Match": f'"{version}"'}
        req = ("PUT", duck_id, headers, price, qty)
        s, h, b = self.api.send("PUT", f"/api/v1/ducks/{duck_id}",
                                raw=to_json({"unitPrice": price, "quantity": qty}).encode(), headers=headers)
        if expect == "missing":
            self.check_problem(req, s, h, b, 428, {"PRECONDITION_REQUIRED"})
            self.bump("edit_no_if_match")
            return
        if expect == "stale":
            self.check_problem(req, s, h, b, 412, {"STALE_VERSION"})
            self.bump("edit_stale")
            return
        clash = self.model.active_lot(d["color"], d["size"], price)
        if clash is not None and clash != duck_id:
            self.check_problem(req, s, h, b, 409, {"DUPLICATE_LOT"})
            self.bump("edit_duplicate")
            return
        d["price"], d["qty"], d["version"] = price, qty, d["version"] + 1
        if s != 200 or Decimal(b["unitPrice"]) != price or b["quantity"] != qty or b["version"] != d["version"] \
                or h.get("ETag") != f'"{d["version"]}"':
            self.fail("edit mismatch", req, s, b)
        self.bump("edit_ok")

    def op_delete(self):
        duck_id = self.any_id()
        req = ("DELETE", duck_id)
        s, h, b = self.api.send("DELETE", f"/api/v1/ducks/{duck_id}")
        if duck_id in self.model.ducks:
            if s != 204:
                self.fail("delete active", req, s, b)
            del self.model.ducks[duck_id]
            self.deleted.add(duck_id)
            self.bump("delete_ok")
        elif duck_id in self.deleted:
            if s != 204:
                self.fail("delete again", req, s, b)
            self.bump("delete_again")
        else:
            self.check_problem(req, s, h, b, 404, {"DUCK_NOT_FOUND"})
            self.bump("delete_missing")

    def op_get(self):
        duck_id = self.any_id()
        s, h, b = self.api.send("GET", f"/api/v1/ducks/{duck_id}")
        if duck_id in self.model.ducks:
            d = self.model.ducks[duck_id]
            if s != 200 or b["quantity"] != d["qty"] or Decimal(b["unitPrice"]) != d["price"] or b["version"] != d["version"] \
                    or h.get("ETag") != f'"{d["version"]}"':
                self.fail("get mismatch", ("GET", duck_id, d), s, b)
        else:
            self.check_problem(("GET", duck_id), s, h, b, 404, {"DUCK_NOT_FOUND"})
        self.bump("get")

    def op_list(self):
        desc = self.rnd.random() < 0.5
        size = self.rnd.choice([1, 3, 20, 100])
        expected = self.model.listing(desc)
        pages = max(1, -(-len(expected) // size))
        page = self.rnd.randint(0, pages)
        s, h, b = self.api.send("GET", f"/api/v1/ducks?sort=quantity,{'desc' if desc else 'asc'}&page={page}&size={size}")
        got = [d["id"] for d in b["items"]]
        if s != 200 or got != expected[page * size:(page + 1) * size] or b["totalItems"] != len(expected):
            self.fail("list mismatch", ("list", desc, page, size), s, {"got": got, "want": expected[page * size:(page + 1) * size]})
        self.bump("list")

    def op_quote(self):
        if self.model.ducks and self.rnd.random() < 0.7:
            d = self.model.ducks[self.rnd.choice(list(self.model.ducks))]
            color, size = d["color"], d["size"]
        else:
            color, size = self.rnd.choice(COLORS), self.rnd.choice(SIZES)
        lots = self.model.lots(color, size)
        total_stock = sum(q for _, _, q in lots)
        qty = self.rnd.choice([1, 100, 101, 1000, 1001, max(1, min(1_000_000, total_stock)), self.rnd.randint(1, 1_000_000)])
        country = self.rnd.choice(ISO_SAMPLE + ["usa", " in ", "Bo"])
        mode = self.rnd.choice(MODES)
        body = {"color": color, "size": self.rnd.choice([size, size.lower()]), "quantity": qty, "country": country,
                "shippingMode": self.rnd.choice([mode, mode.upper()])}
        pinned = None
        if lots and self.rnd.random() < 0.2:
            pinned = self.rnd.choice(lots)
            body["duckId"] = pinned[0]
        req = ("POST /quotes", body)
        s, h, b = self.api.send("POST", "/api/v1/store/quotes", body)
        status, want = expected_quote([pinned] if pinned else lots, color, size, qty, country, mode)
        if status != 200:
            self.check_problem(req, s, h, b, status, {want})
            self.bump("quote_" + want.lower())
            return
        got_lines = [(l["rule"], Decimal(l["amount"])) for l in b["breakdown"]]
        want_lines = [(r, a) for r, a in want["lines"]]
        if s != 200 or Decimal(b["total"]) != want["total"] or got_lines != want_lines \
                or b["packageType"] != want["package"] or b["protections"] != want["protections"] \
                or [(l["duckId"], l["quantity"]) for l in b["lots"]] != want["lots"] \
                or Decimal(b["baseCost"]) != want["base"] or b["request"]["country"] != want["country"]:
            self.fail("quote mismatch", req, s, {"got": b, "want": want})
        if str(b["total"]).count(".") != 1 or len(str(b["total"]).split(".")[1]) != 2:
            self.fail("total not 2 decimals", req, s, b["total"])
        self.bump("quote_ok")

    def op_quote_invalid(self):
        good = {"color": "Red", "size": "Large", "quantity": 1, "country": "US", "shippingMode": "Air"}
        field, value = self.rnd.choice([("country", "XX"), ("country", "India"), ("country", ""), ("shippingMode", "Rail"),
                                        ("quantity", 0), ("quantity", 1_000_001), ("quantity", Decimal("2.5")),
                                        ("color", "Pink"), ("duckId", -1), ("price", 3)])
        body = {**good, field: value}
        s, h, b = self.api.send("POST", "/api/v1/store/quotes", raw=to_json(body).encode())
        self.check_problem(("POST /quotes invalid", body), s, h, b, 400, {"VALIDATION_FAILED"})
        self.bump("quote_invalid")

    def full_check(self):
        s, _, b = self.api.send("GET", "/api/v1/ducks?size=100&page=0")
        ids, page = [], 0
        while True:
            ids += [d["id"] for d in b["items"]]
            for d in b["items"]:
                m = self.model.ducks.get(d["id"])
                if m is None or m["qty"] != d["quantity"] or m["price"] != Decimal(d["unitPrice"]) or m["version"] != d["version"]:
                    self.fail("state drift", ("full check", d["id"]), 200, {"api": d, "model": m})
            page += 1
            if page >= b["totalPages"]:
                break
            s, _, b = self.api.send("GET", f"/api/v1/ducks?size=100&page={page}")
        if sorted(ids) != sorted(self.model.ducks):
            self.fail("active set drift", ("full check",), 200, {"api_only": set(ids) - set(self.model.ducks),
                                                                  "model_only": set(self.model.ducks) - set(ids)})
        lots = [(d["color"], d["size"], d["price"]) for d in self.model.ducks.values()]
        if len(lots) != len(set(lots)):
            self.fail("two active ducks share color, size and price", ("full check",), 200, lots)
        self.bump("full_check")

    # ---- concurrency phases

    def concurrent_adds(self, threads=40, per_thread=10):
        targets = [(self.rnd.choice(COLORS), self.rnd.choice(SIZES), Decimal(f"{self.rnd.randint(1, 50)}.{self.rnd.randint(10, 99)}"))
                   for _ in range(3)]
        # Skip lots an earlier random edit filled to near the INTEGER maximum (that path is tested separately).
        targets = [t for t in targets if (self.model.active_lot(*t) is None
                                          or self.model.ducks[self.model.active_lot(*t)]["qty"] < INT_MAX - 1_000_000)]
        if not targets:
            return
        jobs = [(self.rnd.choice(targets), self.rnd.randint(1, 50)) for _ in range(threads * per_thread)]

        def run(job):
            (c, sz, p), q = job
            s, _, b = self.api.send("POST", "/api/v1/ducks", raw=to_json({"color": c, "size": sz, "unitPrice": p, "quantity": q}).encode(),
                                    headers={"Idempotency-Key": str(uuid.uuid4())})
            return s, b

        with ThreadPoolExecutor(threads) as pool:
            results = list(pool.map(run, jobs))
        bad = [r for r in results if r[0] not in (200, 201)]
        if bad:
            self.fail("concurrent add failed", ("concurrent adds",), bad[0][0], bad[0][1])
        for (c, sz, p) in set(t for t, _ in jobs):
            added = sum(q for (t, q) in jobs if t == (c, sz, p))
            existing = self.model.active_lot(c, sz, p)
            count = sum(1 for (t, _) in jobs if t == (c, sz, p))
            if existing is not None:
                self.model.ducks[existing]["qty"] += added
                self.model.ducks[existing]["version"] += count
            else:
                created = [b for (s, b), (t, _) in zip(results, jobs) if t == (c, sz, p) and s == 201]
                if len(created) != 1:
                    self.fail(f"expected exactly one create for {c} {sz} {p}, got {len(created)}", ("concurrent adds",), 0, created)
                self.model.ducks[created[0]["id"]] = {"color": c, "size": sz, "price": p, "qty": added, "version": count - 1}
        self.bump("concurrent_adds")
        self.full_check()

    def concurrent_same_key(self, threads=25):
        key = str(uuid.uuid4())
        c, sz, p, q = self.rnd.choice(COLORS), self.rnd.choice(SIZES), Decimal("77.77"), 5
        lot = self.model.active_lot(c, sz, p)
        if lot is not None and self.model.ducks[lot]["qty"] > INT_MAX - q:
            return
        body = to_json({"color": c, "size": sz, "unitPrice": p, "quantity": q}).encode()
        with ThreadPoolExecutor(threads) as pool:
            results = list(pool.map(lambda _: self.api.send("POST", "/api/v1/ducks", raw=body, headers={"Idempotency-Key": key}),
                                    range(threads)))
        originals = [r for r in results if r[1].get("Idempotent-Replayed") != "true"]
        if len(originals) != 1 or any(r[2] != results[0][2] for r in results):
            self.fail("same key ran more than once", ("concurrent same key",), len(originals), [r[2] for r in results[:3]])
        b = originals[0][2]
        existing = self.model.active_lot(c, sz, p)
        if existing is not None:
            self.model.ducks[existing]["qty"] += q
            self.model.ducks[existing]["version"] += 1
        else:
            self.model.ducks[b["id"]] = {"color": c, "size": sz, "price": p, "qty": q, "version": 0}
        self.bump("concurrent_same_key")
        self.full_check()

    def concurrent_edits(self, threads=20):
        if not self.model.ducks:
            return
        duck_id = self.rnd.choice(list(self.model.ducks))
        d = self.model.ducks[duck_id]
        etag = f'"{d["version"]}"'
        with ThreadPoolExecutor(threads) as pool:
            results = list(pool.map(lambda i: self.api.send("PUT", f"/api/v1/ducks/{duck_id}",
                                                            raw=to_json({"unitPrice": d["price"], "quantity": i}).encode(),
                                                            headers={"If-Match": etag}), range(threads)))
        wins = [r for r in results if r[0] == 200]
        if len(wins) != 1 or any(r[0] != 412 for r in results if r[0] != 200):
            self.fail("concurrent edits: expected one winner", ("concurrent edits", duck_id), [r[0] for r in results], None)
        d["qty"], d["version"] = wins[0][2]["quantity"], d["version"] + 1
        self.bump("concurrent_edits")
        self.full_check()

    def run(self, ops):
        self.sync()
        weights = [(self.op_add, 22), (self.op_replay, 6), (self.op_add_invalid, 8), (self.op_garbage, 4),
                   (self.op_edit, 14), (self.op_delete, 6), (self.op_get, 8), (self.op_list, 8),
                   (self.op_quote, 20), (self.op_quote_invalid, 4)]
        fns, ws = zip(*weights)
        for i in range(ops):
            self.rnd.choices(fns, ws)[0]()
            if i % 250 == 249:
                self.full_check()
            if i % 1000 == 500:
                self.concurrent_adds()
                self.concurrent_same_key()
                self.concurrent_edits()
        self.concurrent_adds()
        self.concurrent_same_key()
        self.concurrent_edits()
        self.full_check()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--base", default="http://localhost:8080")
    parser.add_argument("--ops", type=int, default=3000)
    parser.add_argument("--seed", type=int, default=1)
    args = parser.parse_args()
    fuzzer = Fuzzer(Api(args.base), args.seed)
    try:
        fuzzer.run(args.ops)
    except Failure as e:
        print(f"FAILED (seed {args.seed}) after {fuzzer.api.calls} requests:\n{e}")
        sys.exit(1)
    print(f"OK: seed {args.seed}, {fuzzer.api.calls} requests, {len(fuzzer.model.ducks)} active ducks, every response matched the model")
    for name in sorted(fuzzer.stats):
        print(f"  {name:22} {fuzzer.stats[name]}")


if __name__ == "__main__":
    main()
