"""Resume checksum-verified Android emulator and API 24 image downloads."""

from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path
import hashlib
import sys
import time
import urllib.request


ROOT = Path(__file__).resolve().parents[1] / ".toolchain"
PACKAGES = [
    (
        "emulator",
        "https://github.com/chenhaoyu25/android-tools-mirror/releases/download/emulator-windows-15004761/emulator-windows_x64-15004761.zip",
        419_394_716,
        16,
        ROOT / "emulator-github-parts",
        ROOT / "emulator-windows.zip",
    ),
    (
        "system24",
        "https://repo.huaweicloud.com/android/repository/sys-img/android/x86-24_r08.zip",
        313_489_224,
        16,
        ROOT / "system24-huawei-parts",
        ROOT / "system24.zip",
    ),
]


def download_part(package, index):
    name, url, size, count, directory, _ = package
    directory.mkdir(parents=True, exist_ok=True)
    span = (size + count - 1) // count
    start = index * span
    end = min(size - 1, start + span - 1)
    expected = end - start + 1
    target = directory / f"{index:02d}.part"
    for attempt in range(100):
        existing = target.stat().st_size if target.exists() else 0
        if existing == expected:
            return name, index
        if existing > expected:
            raise RuntimeError(f"{name} part {index} exceeds expected length")
        request_end = min(end, start + existing + 4 * 1024 * 1024 - 1)
        request = urllib.request.Request(
            url,
            headers={
                "Range": f"bytes={start + existing}-{request_end}",
                "User-Agent": "curl/8.0.1",
            },
        )
        try:
            with urllib.request.urlopen(request, timeout=10) as response:
                if response.status != 206:
                    raise RuntimeError(f"{name} part {index}: HTTP {response.status}")
                content_range = response.headers.get("Content-Range")
                expected_range = f"bytes {start + existing}-{request_end}/{size}"
                if content_range != expected_range:
                    raise RuntimeError(f"{name} part {index}: {content_range}")
                with target.open("ab") as output:
                    while block := response.read(64 * 1024):
                        output.write(block)
                        output.flush()
        except (OSError, TimeoutError) as exc:
            print(f"retry {name} {index} {attempt + 1}: {exc}", flush=True)
            time.sleep(1)
    if target.stat().st_size != expected:
        raise RuntimeError(f"{name} part {index} incomplete")
    return name, index


def main():
    jobs = [
        (package, index)
        for index in range(max(package[3] for package in PACKAGES))
        for package in PACKAGES
        if index < package[3]
    ]
    with ThreadPoolExecutor(max_workers=16) as pool:
        futures = [pool.submit(download_part, package, index) for package, index in jobs]
        for future in as_completed(futures):
            name, index = future.result()
            print(f"ready {name} {index}", flush=True)
    for name, _, size, count, directory, destination in PACKAGES:
        with destination.open("wb") as output:
            for index in range(count):
                with (directory / f"{index:02d}.part").open("rb") as part:
                    while block := part.read(1024 * 1024):
                        output.write(block)
        if destination.stat().st_size != size:
            raise RuntimeError(f"{name}: assembled size mismatch")
        if name == "emulator":
            with destination.open("rb") as package_file:
                digest = hashlib.file_digest(package_file, "sha256").hexdigest()
            expected = "9f2855bfe98e80728e61d45b0ea72ba22f64952c9330559fa4e2cd3698a32231"
            if digest != expected:
                raise RuntimeError(f"{name}: SHA-256 mismatch: {digest}")
        print(f"complete {name}: {destination}", flush=True)


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print(f"download failed: {exc}", file=sys.stderr, flush=True)
        raise
