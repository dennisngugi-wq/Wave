import re, requests, json, sys, os
BASE = os.environ.get("BASE", "http://localhost:8082")
RESULTS = []
def rec(id_, desc, ok, detail=""):
    RESULTS.append((id_, desc, ok, detail))
    print(("PASS" if ok else "FAIL"), id_, desc, ("" if ok else "-> " + str(detail)[:300]))
class U:
    def __init__(self, name):
        self.name = name
        self.s = requests.Session()
    def csrf(self, html):
        m = re.search(r'name="_csrf"\s+value="([^"]+)"', html) or re.search(r'value="([^"]+)"\s+name="_csrf"', html) or re.search(r'name="_csrf" content="([^"]+)"|content="([^"]+)" name="_csrf"', html)
        return next((g for g in m.groups() if g), None) if m else None
    def get(self, path, **kw):
        kw.setdefault("allow_redirects", False)
        return self.s.get(BASE + path, timeout=60, **kw)
    def login(self, user, pw):
        r = self.get("/")
        t = self.csrf(r.text)
        r = self.s.post(BASE + "/login", data={"username": user, "password": pw, "_csrf": t}, allow_redirects=False, timeout=60)
        return r
    def post(self, path, data=None, files=None, page=None, **kw):
        """page = a GET path to scrape a csrf token from (default: path)"""
        data = dict(data or {})
        if "_csrf" not in data:
            r = self.get(page or path.split("?")[0])
            t = self.csrf(r.text) if r.status_code == 200 else None
            if not t:
                r = self.get("/dashboard"); t = self.csrf(r.text)
            data["_csrf"] = t
        return self.s.post(BASE + path, data=data, files=files, allow_redirects=False, timeout=120, **kw)
def loc(r): return r.headers.get("Location", "")
