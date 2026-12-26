"""Дымовой тест: поднимает Paper 26.2 с плагином, ждёт загрузки и выполняет команды консоли."""
from __future__ import annotations

import pathlib
import re
import subprocess
import sys
import threading
import time

ROOT = pathlib.Path(__file__).resolve().parent.parent
SERVER = ROOT / "server"
JAVA = r"C:\Program Files\Java\jdk-25.0.4\bin\java.exe"
JAR = SERVER / "paper-26.2-135.jar"


def main() -> int:
    if not JAR.exists():
        print("нет server/paper-26.2-135.jar")
        return 2
    proc = subprocess.Popen(
        [JAVA, "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
         "-Xms512M", "-Xmx1G", "-jar", str(JAR), "--nogui"],
        cwd=str(SERVER), stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
    )
    lines: list[str] = []
    done = threading.Event()
    started_at = [0.0]

    def decode(raw: bytes) -> str:
        # java.util.logging пишет UTF-8, а консольные сообщения Bukkit/Adventure — в кодировке консоли (cp866).
        for enc in ("utf-8", "cp866"):
            try:
                return raw.decode(enc)
            except UnicodeDecodeError:
                continue
        return raw.decode("utf-8", errors="replace")

    def reader():
        for raw in proc.stdout:
            line = re.sub(r"\x1b\[[0-9;]*m", "", decode(raw.rstrip(b"\r\n")))
            lines.append(line)
            if "Done (" in line:
                started_at[0] = len(lines)
                done.set()

    threading.Thread(target=reader, daemon=True).start()
    if not done.wait(180):
        print("Сервер не запустился за 180 с; последние строки:")
        print("\n".join(lines[-30:]))
        proc.kill()
        return 1

    commands = ["khmel list", "khmel list beer", "khmel list soft", "khmel list hot", "khmel guide", "khmel status", "khmel stats", "khmel top", "khmel give Nobody lager", "khmel reload", "khmel help", "khmel admin"]
    for c in commands:
        time.sleep(0.5)
        proc.stdin.write((c + "\n").encode("utf-8"))
        proc.stdin.flush()
    time.sleep(1.5)
    proc.stdin.write(b"stop\n")
    proc.stdin.flush()
    try:
        proc.wait(timeout=40)
    except subprocess.TimeoutExpired:
        print("Сервер не остановился за 40 с — убиваю")
        proc.kill()
        return 1

    out = "\n".join(lines)
    errors = [l for l in lines[started_at[0]:] if "ERROR" in l or "Exception" in l or "FAILED" in l]
    (SERVER / "smoke-report.txt").write_text(out, encoding="utf-8")
    print(f"exit={proc.returncode}; lines after Done: {len(lines) - started_at[0]}; errors={len(errors)}")
    if "Напитков: 37, рецептов: 25" not in out:
        print("MISSING enable message about 37 drinks and 25 recipes")
        return 1
    if "Светлый лагер" not in out or "Глинтвейн" not in out:
        print("MISSING drink names in list output")
        return 1
    if errors:
        print("ERRORS IN LOG (see server/smoke-report.txt):")
        for e in errors[:20]:
            print(e.encode("ascii", "replace").decode("ascii"))
        return 1
    print("SMOKE_OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
