"""Build all supported versions from a single checked-out client."""

import subprocess
import sys
from pathlib import Path

if __name__ == "__main__":
    for script in (
        "inputs",
        "libraries",
        "mapping",
        "runtime",
        "build",
        "package_mod",
        "probe",
        "release",
    ):
        subprocess.run(
            [sys.executable, "-X", "utf8", script + ".py"],
            cwd=Path(__file__).resolve().parent,
            check=True,
        )
