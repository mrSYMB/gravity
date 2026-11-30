"""Package the existing approved launcher PNGs as ICO frames, without editing pixels."""
from pathlib import Path
import hashlib
import json
import struct

root = Path(__file__).resolve().parents[2]
source = root / "android/app/src/main/res"
frames = []
provenance = []
for density in ["mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"]:
    path = source / ("mipmap-" + density) / "ic_launcher.png"
    data = path.read_bytes()
    assert data[:8] == b"\x89PNG\r\n\x1a\n"
    width, height = struct.unpack(">II", data[16:24])
    assert width == height and 1 <= width <= 256
    frames.append((width, data))
    provenance.append({"source": path.relative_to(root).as_posix(), "size": width,
                       "sha256": hashlib.sha256(data).hexdigest()})
offset = 6 + 16 * len(frames)
directory = bytearray(struct.pack("<HHH", 0, 1, len(frames)))
for size, data in frames:
    directory += struct.pack("<BBBBHHII", size % 256, size % 256, 0, 0, 1, 32, len(data), offset)
    offset += len(data)
asset = Path(__file__).parent / "Assets"
asset.mkdir(exist_ok=True)
(asset / "Gravity.ico").write_bytes(directory + b"".join(data for _, data in frames))
(asset / "provenance.json").write_text(json.dumps({
    "description": "Approved grayscale Gravity launcher artwork, unchanged PNG frames in ICO container",
    "frames": provenance,
}, indent=2) + "\n", encoding="utf-8")
print("Packaged approved Gravity icon: " + ", ".join(str(size) for size, _ in frames))
