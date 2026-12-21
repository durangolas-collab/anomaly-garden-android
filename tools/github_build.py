#!/usr/bin/env python3
"""Заливает проект в GitHub, запускает сборку APK и скачивает артефакт.

Токен читается только из переменной окружения GITHUB_TOKEN.
"""
import json
import os
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.request
import zipfile
from pathlib import Path

API = "https://api.github.com"
TOKEN = os.environ.get("GITHUB_TOKEN", "").strip()
WORKFLOW = "build.yml"
ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT.parent / "deliverables"


def die(msg):
    print(f"ОШИБКА: {msg}", file=sys.stderr)
    sys.exit(1)


def redact(text):
    return text.replace(TOKEN, "<token>") if TOKEN else text


class StripAuthOnRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        new = super().redirect_request(req, fp, code, msg, headers, newurl)
        if new is not None:
            new.remove_header("Authorization")
        return new


def api(path, method="GET", payload=None, allow_404=False):
    data = json.dumps(payload).encode() if payload is not None else None
    req = urllib.request.Request(
        f"{API}{path}",
        data=data,
        method=method,
        headers={
            "Authorization": f"Bearer {TOKEN}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "anomaly-garden-build",
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            body = resp.read().decode("utf-8")
            return json.loads(body) if body else {}
    except urllib.error.HTTPError as e:
        detail = e.read().decode()[:500]
        if e.code == 404 and allow_404:
            return None
        die(f"GitHub API {method} {path}: HTTP {e.code}: {redact(detail)}")


def run(cmd, cwd=None, check=True):
    safe = ["<remote>" if "x-access-token" in c else redact(c) for c in cmd]
    print("$", " ".join(safe), flush=True)
    return subprocess.run(cmd, cwd=cwd, check=check, text=True, capture_output=True)


def main():
    if not TOKEN:
        die("Не задан GITHUB_TOKEN")

    user = api("/user")
    login = user.get("login")
    if not login:
        die(f"Не удалось получить логин: {user}")
    print(f"Авторизован как: {login}", flush=True)

    candidates = ["anomaly-garden-android", "anomaly-garden",
                  f"anomaly-garden-{int(time.time()) % 100000}"]
    repo_name = None
    branch = "main"
    for name in candidates:
        info = api(f"/repos/{login}/{name}", allow_404=True)
        if info is None:
            api("/user/repos", method="POST", payload={
                "name": name,
                "private": False,
                "description": "Аномальный Сад — пиксельный три-в-ряд с огородом",
                "auto_init": False,
            })
            print(f"Создан репозиторий {login}/{name}", flush=True)
            repo_name = name
            branch = "main"
            break
        print(f"Используем существующий репозиторий {login}/{name}", flush=True)
        repo_name = name
        branch = info.get("default_branch") or "main"
        break
    if not repo_name:
        die("Не удалось выбрать имя репозитория")

    repo = f"{login}/{repo_name}"
    if not (ROOT / ".git").exists():
        run(["git", "init", "-b", branch], cwd=ROOT)
    run(["git", "config", "user.name", "Anomaly Garden Builder"], cwd=ROOT)
    run(["git", "config", "user.email", "build@local"], cwd=ROOT)
    run(["git", "add", "-A"], cwd=ROOT)
    status = subprocess.run(["git", "status", "--porcelain"], cwd=ROOT,
                            capture_output=True, text=True).stdout
    if status.strip():
        r = run(["git", "commit", "-m", "Build Anomaly Garden v1.4.1"], cwd=ROOT, check=False)
        if r.returncode != 0:
            print(redact(r.stdout[-500:] + r.stderr[-500:]))

    remote = f"https://x-access-token:{TOKEN}@github.com/{repo}.git"
    remotes = subprocess.run(["git", "remote"], cwd=ROOT, capture_output=True, text=True).stdout.split()
    if "origin" in remotes:
        run(["git", "remote", "set-url", "origin", remote], cwd=ROOT)
    else:
        run(["git", "remote", "add", "origin", remote], cwd=ROOT)
    push = run(["git", "push", "-f", "origin", f"HEAD:{branch}"], cwd=ROOT, check=False)
    clean_remote = f"https://github.com/{repo}.git"
    run(["git", "remote", "set-url", "origin", clean_remote], cwd=ROOT, check=False)
    if push.returncode != 0:
        die(f"git push failed: {redact(push.stderr[-500:])}")
    print("Код загружен", flush=True)

    run_id = os.environ.get("RUN_ID", "").strip()
    if not run_id and len(sys.argv) > 1:
        run_id = sys.argv[1].strip()
    if run_id:
        print(f"Используем уже запущенный run #{run_id}", flush=True)
    else:
        dispatched = False
        for attempt in range(12):
            try:
                api(f"/repos/{repo}/actions/workflows/{WORKFLOW}/dispatches",
                    method="POST", payload={"ref": branch})
                dispatched = True
                break
            except SystemExit:
                if attempt == 11:
                    die("Не удалось запустить workflow")
                time.sleep(5)
        if not dispatched:
            die("Workflow не запущен")
        print("Workflow запущен", flush=True)
        time.sleep(8)

    if not run_id:
        for _ in range(60):
            runs = api(f"/repos/{repo}/actions/runs?event=workflow_dispatch&per_page=10")
            ids = [r["id"] for r in runs.get("workflow_runs", [])
                   if r.get("head_branch") == branch]
            if ids:
                run_id = max(ids)
                break
            time.sleep(5)
    if not run_id:
        die("Не найден запуск workflow")
    print(f"Run #{run_id}: ожидание сборки…", flush=True)

    last = ""
    for _ in range(160):
        info = api(f"/repos/{repo}/actions/runs/{run_id}")
        status = info.get("status")
        conclusion = info.get("conclusion")
        if status != last:
            print(f"  статус: {status} {conclusion or ''}", flush=True)
            last = status
        if status == "completed":
            if conclusion != "success":
                die(f"Сборка завершилась: {conclusion}")
            break
        time.sleep(10)
    else:
        die("Таймаут ожидания сборки")

    OUT.mkdir(parents=True, exist_ok=True)
    artifacts = api(f"/repos/{repo}/actions/runs/{run_id}/artifacts").get("artifacts", [])
    if not artifacts:
        die("Артефакты не найдены")
    for a in artifacts:
        name = a["name"]
        req = urllib.request.Request(
            a["archive_download_url"],
            headers={"Authorization": f"Bearer {TOKEN}", "User-Agent": "anomaly-garden-build"},
        )
        target_dir = OUT / name
        target_dir.mkdir(parents=True, exist_ok=True)
        zip_path = target_dir / f"{name}.zip"
        opener = urllib.request.build_opener(StripAuthOnRedirect)
        with opener.open(req, timeout=300) as resp, open(zip_path, "wb") as f:
            shutil.copyfileobj(resp, f)
        with zipfile.ZipFile(zip_path) as z:
            z.extractall(target_dir)
        print(f"Артефакт: {target_dir}", flush=True)

    for apk in sorted(OUT.rglob("*.apk")):
        dst = OUT / apk.name
        if apk.resolve() != dst.resolve():
            shutil.copy2(apk, dst)
        print(f"APK: {dst} ({apk.stat().st_size} bytes)", flush=True)
    print("Готово", flush=True)


if __name__ == "__main__":
    main()
