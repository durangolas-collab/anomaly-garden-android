#!/usr/bin/env python3
"""Печатает короткий отрывок лога упавшего шага GitHub Actions."""
import io
import json
import os
import sys
import urllib.request
import zipfile

TOKEN = os.environ.get("GITHUB_TOKEN", "").strip()
RUN = sys.argv[1] if len(sys.argv) > 1 else ""
REPO = sys.argv[2] if len(sys.argv) > 2 else "durangolas-collab/anomaly-garden"
API = "https://api.github.com"


class StripAuth(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        new = super().redirect_request(req, fp, code, msg, headers, newurl)
        if new is not None:
            new.remove_header("Authorization")
        return new


def get_json(url):
    h = {"Accept": "application/vnd.github+json", "User-Agent": "log-fetch",
         "X-GitHub-Api-Version": "2022-11-28"}
    if TOKEN:
        h["Authorization"] = f"Bearer {TOKEN}"
    return json.load(urllib.request.urlopen(
        urllib.request.Request(url, headers=h), timeout=60))


jobs = get_json(f"{API}/repos/{REPO}/actions/runs/{RUN}/jobs")
for job in jobs.get("jobs", []):
    if job.get("conclusion") != "failure":
        continue
    print("FAILED JOB:", job["name"])
    detail = get_json(job["url"])
    for step in detail.get("steps", []):
        if step.get("conclusion") == "failure":
            print("FAILED STEP:", step["name"])

    req = urllib.request.Request(
        f"{API}/repos/{REPO}/actions/jobs/{job['id']}/logs",
        headers={"Authorization": f"Bearer {TOKEN}",
                 "Accept": "application/vnd.github+json",
                 "User-Agent": "log-fetch"})
    raw = urllib.request.build_opener(StripAuth).open(req, timeout=120).read()
    text = raw.decode("utf-8", "replace")
    if raw.startswith(b"PK"):
        with zipfile.ZipFile(io.BytesIO(raw)) as z:
            text = "\n".join(z.read(n).decode("utf-8", "replace") for n in z.namelist())
    lines = [l.split("Z ", 1)[-1] for l in text.splitlines()]

    keys = ("FAILURE: Build failed", "What went wrong", "error:", "Execution failed",
            "FAILED", "A problem occurred", "Caused by:", "BUILD FAILED")
    hits = [i for i, l in enumerate(lines) if any(k in l for k in keys)]
    shown = set()
    count = 0
    for i in hits:
        if count >= 45:
            break
        lo, hi = max(0, i - 3), min(len(lines), i + 12)
        if any(j in shown for j in range(lo, hi)):
            continue
        print("-----")
        print("\n".join(lines[lo:hi]))
        shown.update(range(lo, hi))
        count += 1
