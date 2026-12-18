#!/usr/bin/env python3
"""Печатает лог失敗нувшего шага GitHub Actions (токен только из env)."""
import io
import json
import os
import sys
import urllib.request
import zipfile

class StripAuth(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        new = super().redirect_request(req, fp, code, msg, headers, newurl)
        if new is not None:
            new.remove_header("Authorization")
        return new

OPENER = urllib.request.build_opener(StripAuth)

TOKEN = os.environ.get("GITHUB_TOKEN", "").strip()
RUN = sys.argv[1] if len(sys.argv) > 1 else ""
API = "https://api.github.com"


def get(url, headers=None):
    h = {"Accept": "application/vnd.github+json", "User-Agent": "log-fetch",
         "X-GitHub-Api-Version": "2022-11-28"}
    if TOKEN:
        h["Authorization"] = f"Bearer {TOKEN}"
    if headers:
        h.update(headers)
    return urllib.request.urlopen(urllib.request.Request(url, headers=h), timeout=60)


repo = "durangolas-collab/anomaly-garden"
jobs = json.load(get(f"{API}/repos/{repo}/actions/runs/{RUN}/jobs"))
for job in jobs.get("jobs", []):
    if job.get("conclusion") != "failure":
        continue
    print("FAILED JOB:", job["name"])
    with get(job["url"]) as r:
        detail = json.load(r)
    for step in detail.get("steps", []):
        if step.get("conclusion") == "failure":
            print("FAILED STEP:", step["name"])
    url = f"{API}/repos/{repo}/actions/jobs/{job['id']}/logs"
    try:
        req = urllib.request.Request(url, headers={
            "Authorization": f"Bearer {TOKEN}",
            "Accept": "application/vnd.github+json",
            "User-Agent": "log-fetch",
        })
        raw = OPENER.open(req, timeout=120).read()
    except Exception as ex:
        print("cannot download logs:", ex)
        continue
    if not raw.startswith(b"PK"):
        print("=== raw log ===")
        print(raw.decode("utf-8", "replace")[-12000:])
        continue
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        for name in z.namelist():
            txt = z.read(name).decode("utf-8", "replace")
            if "Build release APK" in name or True:
                lines = txt.splitlines()
                for i, line in enumerate(lines):
                    if any(k in line for k in ("FAILURE", "error:", "FAILED", "What went wrong",
                                               "Execution failed", "A problem occurred")):
                        print("\n".join(lines[max(0, i - 6):i + 25]))
                        print("-----")
                print("=== full tail of", name, "===")
                print("\n".join(lines[-80:]))
