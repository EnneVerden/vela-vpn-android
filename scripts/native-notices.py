"""Bundle the license files of the Go modules in the Android build."""
import json
from pathlib import Path
import subprocess
import sys

out = Path(sys.argv[1])
deps = subprocess.check_output(["go", "list", "-buildvcs=false", "-tags", "with_gvisor", "-deps", "-f",
    '{{if .Module}}{{.Module.Dir}}{{end}}', "."], text=True)
notices = []
for dirname in sorted(set(deps.splitlines()) - {"", str(Path.cwd())}):
    module = Path(dirname)
    meta = subprocess.check_output(["go", "mod", "edit", "-json", str(module / "go.mod")], text=True) if (module / "go.mod").exists() else None
    name = json.loads(meta)["Module"]["Path"] if meta else module.name
    texts = sorted(p for p in module.iterdir() if p.is_file() and
                   p.name.upper().startswith(("LICENSE", "LICENCE", "COPYING", "NOTICE", "PATENTS")))
    if not texts:
        print(f"Review license for {name}", file=sys.stderr)
    for p in texts:
        notices.append(f"{name} · {p.name}\n\n" + p.read_text(errors="replace"))
goroot = Path(subprocess.check_output(["go", "env", "GOROOT"], text=True).strip())
notices += ["Go standard library\n\n" + (goroot / "LICENSE").read_text(),
            Path("../NOTICE").read_text(), Path("../LICENSE").read_text()]
out.parent.mkdir(parents=True, exist_ok=True)
out.write_text("\n\n".join(notices))
