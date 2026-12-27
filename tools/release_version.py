"""Release names shared by distribution verification and installation tools."""
from pathlib import Path
import os
import re

_properties = Path(__file__).resolve().parents[1] / "gradle.properties"
VERSION = os.getenv("KALEIDOSCOPE_VERSION") or next(
    line.split("=", 1)[1].strip() for line in _properties.read_text("utf8").splitlines()
    if line.startswith("releaseVersion=")
)
if not re.fullmatch(r"[0-9]+(?:[.][0-9]+){2}(?:[-+][A-Za-z0-9.-]+)?", VERSION):
    raise ValueError("Invalid releaseVersion")
